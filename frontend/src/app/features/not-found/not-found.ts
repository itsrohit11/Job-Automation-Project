import { ChangeDetectionStrategy, Component } from '@angular/core';
import { RouterLink } from '@angular/router';

@Component({
  selector: 'app-not-found',
  imports: [RouterLink],
  changeDetection: ChangeDetectionStrategy.OnPush,
  template: `
    <section class="card nf">
      <h1>Page not found</h1>
      <p class="muted">That page does not exist. <a routerLink="/dashboard">Back to the dashboard</a></p>
    </section>
  `,
  styles: `.nf { max-width: 560px; margin: 3rem auto; text-align: center; padding: 2.5rem; }`,
})
export class NotFound {}
