import { ChangeDetectionStrategy, Component, DestroyRef, OnInit, inject, signal } from '@angular/core';
import { takeUntilDestroyed } from '@angular/core/rxjs-interop';
import { MatProgressBarModule } from '@angular/material/progress-bar';
import { DiscoveryApi } from '../../core/api/discovery-api';
import { SourceInfo } from '../../core/models';
import { StatusChip } from '../../shared/status-chip';
import { PageIcon } from '../../shared/page-icon';

const LEVEL_LABELS: Record<string, { label: string; tone: string }> = {
  AUTOMATED: { label: 'Read automatically', tone: 'SUCCEEDED' },
  PLANNED: { label: 'Planned', tone: 'REQUESTED' },
  NOT_AUTOMATED: { label: 'Not automated', tone: 'PARTIAL' },
};


@Component({
  selector: 'app-integration-settings',
  imports: [MatProgressBarModule, StatusChip, PageIcon],
  changeDetection: ChangeDetectionStrategy.OnPush,
  template: `
    <h1><app-page-icon feature="integration-settings" />Integration Settings</h1>
    <p class="muted intro">Where jobs come from, said plainly. Anything that would break a site's rules is deliberately not automated.</p>

    @if (loading()) {
      <mat-progress-bar mode="indeterminate" />
    }
    @if (failed()) {
      <p class="error-box" role="alert">Could not load the list of sources. Check that the services are running, then reload.</p>
    }

    <section class="card">
      <h2>Job sources</h2>
      <ul class="sources">
        @for (s of sources(); track s.id) {
          <li>
            <div class="head">
              <strong>{{ s.name }}</strong>
              <app-status-chip [status]="level(s).tone" [label]="level(s).label" />
            </div>
            <p class="muted">{{ s.description }}</p>
          </li>
        }
      </ul>
    </section>

    <section class="card">
      <h2>Claude (AI) and e-mail</h2>
      <p class="muted">
        Settings for the AI model, its monthly budget, and e-mail notifications appear here when those parts are built (AI analysis in Phase 4, e-mail in
        Phase 9). No API key or password is ever entered on this screen: they stay in your private <code>.env</code> file.
      </p>
    </section>
  `,
  styles: `
    .intro { margin: 4px 0 20px; max-width: 760px; }
    h2 { margin: 0 0 .5rem; }
    .sources { list-style: none; margin: 0; padding: 0; li { padding: .6rem 0; border-bottom: 1px solid var(--border); &:last-child { border-bottom: 0; } } }
    .head { display: flex; gap: .75rem; align-items: center; flex-wrap: wrap; }
    p { margin: .25rem 0 0; }
  `,
})
export class IntegrationSettings implements OnInit {
  private readonly api = inject(DiscoveryApi);
  private readonly destroyRef = inject(DestroyRef);

  protected readonly sources = signal<readonly SourceInfo[]>([]);
  protected readonly loading = signal(true);
  protected readonly failed = signal(false);

  ngOnInit(): void {
    this.api
      .sources()
      .pipe(takeUntilDestroyed(this.destroyRef))
      .subscribe({
        next: (s) => {
          this.sources.set(s);
          this.loading.set(false);
        },
        error: () => {
          this.loading.set(false);
          this.failed.set(true);
        },
      });
  }

  protected level(s: SourceInfo): { label: string; tone: string } {
    return LEVEL_LABELS[s.level] ?? { label: s.level, tone: 'neutral' };
  }
}
