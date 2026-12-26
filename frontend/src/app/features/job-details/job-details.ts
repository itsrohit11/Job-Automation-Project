import { ChangeDetectionStrategy, Component, input } from '@angular/core';
import { RouterLink } from '@angular/router';
import { JobPanel } from '../../shared/job-panel';
import { PageIcon } from '../../shared/page-icon';

/** One job on a page of its own: opened from Job Discovery, or from a saved address. */
@Component({
  selector: 'app-job-details',
  imports: [JobPanel, PageIcon, RouterLink],
  changeDetection: ChangeDetectionStrategy.OnPush,
  template: `
    @if (id(); as jobId) {
      <p class="back"><a routerLink="/job-discovery">← Back to Job Discovery</a></p>
      <article class="card panel"><app-job-panel [jobId]="jobId" pageTitle /></article>
    } @else {
      <h1><app-page-icon feature="job-details" />Job Details</h1>
      <section class="card">
        <p>Pick a job on the <a routerLink="/job-discovery">Job Discovery</a> screen to see its full description here.</p>
      </section>
    }
  `,
  styles: `
    .back { margin: 0 0 12px; a { font-weight: 500; text-decoration: none; } }
    .panel { padding: 0; }
    h1 { margin-bottom: 16px; }
    section p { margin: 0; }
  `,
})
export class JobDetails {
  /** Bound from the route parameter :id. */
  readonly id = input<string>();
}
