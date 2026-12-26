import { HttpErrorResponse } from '@angular/common/http';
import { ChangeDetectionStrategy, Component, DestroyRef, inject, signal } from '@angular/core';
import { takeUntilDestroyed } from '@angular/core/rxjs-interop';
import { MatProgressBarModule } from '@angular/material/progress-bar';
import { ProfileApi } from '../../core/api/profile-api';
import { mapHttpError } from '../../core/error-mapper';
import { NotificationService } from '../../core/notification.service';
import { Profile } from '../../core/models';
import { FieldConfig } from '../../shared/field-config';
import { RecordForm } from '../../shared/record-form.component';

export const PERSONAL_FIELDS: readonly FieldConfig[] = [
  { kind: 'text', key: 'fullName', label: 'Full name', maxLength: 200 },
  { kind: 'text', key: 'headline', label: 'Headline', maxLength: 200, hint: 'e.g. Backend engineer · Java · Spring Boot' },
  { kind: 'email', key: 'email', label: 'Email', maxLength: 200 },
  { kind: 'text', key: 'phone', label: 'Phone', maxLength: 40 },
  { kind: 'text', key: 'city', label: 'City', maxLength: 100 },
  { kind: 'text', key: 'country', label: 'Country', maxLength: 100 },
  { kind: 'url', key: 'linkedinUrl', label: 'LinkedIn profile', maxLength: 300 },
  { kind: 'url', key: 'githubUrl', label: 'GitHub profile', maxLength: 300 },
  { kind: 'url', key: 'portfolioUrl', label: 'Portfolio / website', maxLength: 300 },
  { kind: 'number', key: 'noticePeriodDays', label: 'Notice period (days)', min: 0, max: 365, step: 1 },
  { kind: 'textarea', key: 'summary', label: 'Professional summary', maxLength: 5000, rows: 5, hint: 'Written by you. It is only reused, never rewritten with new claims.' },
];

@Component({
  selector: 'app-personal-tab',
  imports: [RecordForm, MatProgressBarModule],
  changeDetection: ChangeDetectionStrategy.OnPush,
  template: `
    <h2>Personal information</h2>
    @if (loading()) {
      <mat-progress-bar mode="indeterminate" />
    } @else if (loadFailed()) {
      <p class="error-box" role="alert">Could not load your profile. Check that the services are running, then reload.</p>
    } @else {
      <app-record-form [fields]="fields" [value]="profile()" [saving]="saving()" [serverErrors]="errors()" submitLabel="Save personal information" (saved)="save($event)" />
    }
  `,
  styles: `h2 { margin: 0 0 1rem; }`,
})
export class PersonalTab {
  private readonly api = inject(ProfileApi);
  private readonly notifications = inject(NotificationService);
  private readonly destroyRef = inject(DestroyRef);

  protected readonly fields = PERSONAL_FIELDS;
  protected readonly profile = signal<Profile | null>(null);
  protected readonly loading = signal(true);
  protected readonly loadFailed = signal(false);
  protected readonly saving = signal(false);
  protected readonly errors = signal<readonly string[]>([]);

  constructor() {
    this.api
      .getProfile()
      .pipe(takeUntilDestroyed(this.destroyRef))
      .subscribe({
        next: (p) => {
          this.profile.set(p);
          this.loading.set(false);
        },
        error: () => {
          this.loading.set(false);
          this.loadFailed.set(true);
        },
      });
  }

  protected save(payload: Record<string, unknown>): void {
    this.saving.set(true);
    this.errors.set([]);
    this.api.saveProfile(payload as unknown as Profile).subscribe({
      next: (saved) => {
        this.saving.set(false);
        this.profile.set(saved);
        this.notifications.show('success', 'Personal information saved.', undefined, 4000);
      },
      error: (e: unknown) => {
        this.saving.set(false);
        const ui = e instanceof HttpErrorResponse ? mapHttpError(e) : null;
        this.errors.set(ui && (ui.status === 400 || ui.status === 409) ? (ui.details.length ? ui.details : [ui.message]) : []);
      },
    });
  }
}
