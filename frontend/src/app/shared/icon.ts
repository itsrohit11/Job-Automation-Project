import { ChangeDetectionStrategy, Component, computed, input } from '@angular/core';
import { ICONS, IconName } from './icons';

/**
 * An inline SVG icon. It is decorative (aria-hidden): the text next to it always says what it means,
 * so icons never change the accessible name of a button or link.
 */
@Component({
  selector: 'app-icon',
  changeDetection: ChangeDetectionStrategy.OnPush,
  host: { 'aria-hidden': 'true', '[style.--icon-size]': 'sizePx()' },
  template: `<svg viewBox="0 -960 960 960" focusable="false"><path [attr.d]="path()" /></svg>`,
  styles: `
    :host { display: inline-flex; flex: none; width: var(--icon-size, 20px); height: var(--icon-size, 20px); line-height: 0; vertical-align: middle; }
    svg { width: 100%; height: 100%; fill: currentColor; }
  `,
})
export class Icon {
  readonly name = input.required<IconName>();
  readonly size = input<number>(20);
  protected readonly path = computed(() => ICONS[this.name()]);
  protected readonly sizePx = computed(() => `${this.size()}px`);
}
