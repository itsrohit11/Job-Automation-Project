import { ChangeDetectionStrategy, Component, inject } from '@angular/core';
import { ActivatedRoute } from '@angular/router';
import { Icon } from '../../shared/icon';
import { PageIcon } from '../../shared/page-icon';

/** Honest stand-in for screens whose backend phase has not been delivered yet. */
@Component({
  selector: 'app-placeholder',
  changeDetection: ChangeDetectionStrategy.OnPush,
  imports: [PageIcon, Icon],
  template: `
    <h1><app-page-icon [feature]="path" />{{ title }}</h1>
    <section class="card soon">
      <span class="soon-icon"><app-icon name="construction" [size]="28" /></span>
      <div>
        <p class="desc">{{ description }}</p>
        <p class="muted">Not built yet. Planned for roadmap <strong>Phase {{ phase }}</strong>.</p>
      </div>
    </section>
  `,
  styles: `
    h1 { margin-bottom: 1rem; }
    .soon { display: flex; gap: 1.1rem; align-items: flex-start; max-width: 720px; padding: 1.5rem 1.6rem; }
    .soon-icon { flex: none; display: grid; place-items: center; width: 52px; height: 52px; border-radius: 14px; background: var(--warn-bg); color: var(--warn); }
    .desc { margin: 0 0 .4rem; font-size: 1.02rem; }
    .muted { margin: 0; }
  `,
})
export class Placeholder {
  private readonly route = inject(ActivatedRoute).snapshot;
  private readonly data = this.route.data;
  protected readonly path = this.route.routeConfig?.path ?? '';
  protected readonly title = this.data['title'] as string;
  protected readonly description = this.data['description'] as string;
  protected readonly phase = this.data['phase'] as number;
}
