import { ChangeDetectionStrategy, Component, computed, input } from '@angular/core';
import { FEATURES } from '../features/feature-registry';
import { Icon } from './icon';
import { IconName } from './icons';

/**
 * The coloured icon tile shown in a page title. It uses the same icon and section colour as the screen's menu
 * entry, so the page and its menu item are recognisably the same. Decorative: the heading text is unchanged.
 */
@Component({
  selector: 'app-page-icon',
  imports: [Icon],
  changeDetection: ChangeDetectionStrategy.OnPush,
  host: { 'aria-hidden': 'true', '[attr.data-group]': 'entry()?.group ?? "overview"' },
  template: `<app-icon [name]="iconName()" [size]="20" />`,
  styles: `
    :host {
      display: inline-grid; place-items: center; flex: none; width: 38px; height: 38px; border-radius: 10px;
      color: var(--tile, var(--g-overview)); background: var(--tile-bg, var(--g-overview-bg));
    }
  `,
})
export class PageIcon {
  /** The screen's path in the feature registry, e.g. "job-discovery". */
  readonly feature = input.required<string>();
  protected readonly entry = computed(() => FEATURES.find((f) => f.path === this.feature()));
  protected readonly iconName = computed<IconName>(() => this.entry()?.icon ?? 'space_dashboard');
}
