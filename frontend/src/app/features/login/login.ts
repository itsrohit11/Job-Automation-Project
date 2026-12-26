import { HttpErrorResponse } from '@angular/common/http';
import { ChangeDetectionStrategy, Component, inject, signal } from '@angular/core';
import { FormControl, FormGroup, ReactiveFormsModule, Validators } from '@angular/forms';
import { MatButtonModule } from '@angular/material/button';
import { MatFormFieldModule } from '@angular/material/form-field';
import { MatInputModule } from '@angular/material/input';
import { ActivatedRoute, Router } from '@angular/router';
import { AuthService, safeReturnUrl } from '../../core/auth/auth.service';
import { mapHttpError } from '../../core/error-mapper';
import { Icon } from '../../shared/icon';

@Component({
  selector: 'app-login',
  imports: [ReactiveFormsModule, MatFormFieldModule, MatInputModule, MatButtonModule, Icon],
  changeDetection: ChangeDetectionStrategy.OnPush,
  template: `
    <main class="wrap">
      <form class="card" [formGroup]="form" (ngSubmit)="submit()" novalidate>
        <span class="logo" aria-hidden="true"><app-icon name="work" [size]="24" /></span>
        <h1>Job Automation</h1>
        <p class="muted">Sign in to continue. This application runs on your own computer.</p>

        @if (expired) {
          <p class="notice" role="status"><app-icon name="info" [size]="18" />Your session ended. Please sign in again.</p>
        }
        @if (error()) {
          <p class="error-box" role="alert">{{ error() }}</p>
        }

        <mat-form-field appearance="outline">
          <mat-label>Username</mat-label>
          <input matInput formControlName="username" autocomplete="username" autofocus />
          <mat-error>Enter your username</mat-error>
        </mat-form-field>
        <mat-form-field appearance="outline">
          <mat-label>Password</mat-label>
          <input matInput type="password" formControlName="password" autocomplete="current-password" />
          <mat-error>Enter your password</mat-error>
        </mat-form-field>

        <button mat-flat-button type="submit" class="submit" [disabled]="busy()">{{ busy() ? 'Signing in…' : 'Sign in' }}</button>
        <p class="foot"><app-icon name="lock" [size]="14" />Your data stays on this computer.</p>
      </form>
    </main>
  `,
  styles: `
    .wrap { min-height: 100vh; display: grid; place-items: center; padding: 16px; }
    form { width: min(400px, 100%); display: flex; flex-direction: column; padding: 36px 32px 24px; box-shadow: var(--shadow); border-radius: 18px; }
    .logo { display: grid; place-items: center; width: 46px; height: 46px; border-radius: 13px; color: #fff; margin-bottom: 18px; background: #2457d6; }
    .muted { margin: 0 0 24px; }
    .notice { display: flex; gap: .5rem; align-items: center; background: var(--info-bg); color: var(--info); border: 1px solid var(--info-border); border-radius: 10px; padding: .55rem .75rem; margin: 0 0 1rem; }
    .submit { height: 44px; margin-top: .25rem; }
    .foot { display: flex; align-items: center; justify-content: center; gap: .35rem; margin: 1.1rem 0 0; font-size: 13px; color: var(--text-faint); }
  `,
})
export class Login {
  private readonly auth = inject(AuthService);
  private readonly router = inject(Router);
  private readonly route = inject(ActivatedRoute);

  protected readonly expired = this.route.snapshot.queryParamMap.get('reason') === 'expired';
  protected readonly busy = signal(false);
  protected readonly error = signal('');
  protected readonly form = new FormGroup({
    username: new FormControl('', { nonNullable: true, validators: [Validators.required] }),
    password: new FormControl('', { nonNullable: true, validators: [Validators.required] }),
  });

  protected submit(): void {
    this.form.markAllAsTouched();
    if (this.form.invalid || this.busy()) return;
    this.busy.set(true);
    this.error.set('');
    const { username, password } = this.form.getRawValue();
    this.auth.login(username.trim(), password).subscribe({
      next: () => {
        void this.router.navigateByUrl(safeReturnUrl(this.route.snapshot.queryParamMap.get('returnUrl')));
      },
      error: (e: unknown) => {
        this.busy.set(false);
        this.form.controls.password.reset('');
        this.error.set(e instanceof HttpErrorResponse ? mapHttpError(e).message : 'Sign-in failed. Please try again.');
      },
    });
  }
}
