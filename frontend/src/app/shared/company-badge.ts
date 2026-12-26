import { ChangeDetectionStrategy, Component, computed, input } from '@angular/core';
import { companyInitials } from '../core/format';

/** White text is readable (at least 4.5:1) on every one of these. */
const COLOURS = ['#1e40af', '#0f766e', '#166534', '#9a3412', '#475569', '#155e75', '#9f1239', '#854d0e'];

/**
 * A company's initials on a colour that is always the same for that company. Decorative: the name is written next to it,
 * so the letters are drawn by CSS and are neither read aloud nor copied with the text.
 */
@Component({
  selector: 'app-company-badge',
  changeDetection: ChangeDetectionStrategy.OnPush,
  host: { 'aria-hidden': 'true', '[attr.data-initials]': 'initials()', '[style.background]': 'colour()', '[style.--size.px]': 'size()' },
  template: '',
  styles: `
    :host {
      flex: none; display: inline-grid; place-items: center; width: var(--size); height: var(--size); border-radius: calc(var(--size) * .27);
      color: #fff; font-size: calc(var(--size) * .37); font-weight: 650; line-height: 1; vertical-align: middle;
    }
    :host::before { content: attr(data-initials); }
  `,
})
export class CompanyBadge {
  readonly name = input.required<string | null>();
  readonly size = input(36);
  protected readonly initials = computed(() => companyInitials(this.name()));
  protected readonly colour = computed(() => {
    let hash = 0;
    for (const ch of (this.name() ?? '').toLowerCase()) hash = (hash * 31 + ch.charCodeAt(0)) >>> 0;
    return COLOURS[hash % COLOURS.length];
  });
}
