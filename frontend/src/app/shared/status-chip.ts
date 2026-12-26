import { ChangeDetectionStrategy, Component, computed, input } from '@angular/core';
import { RUN_STATUS_LABELS, Tone, runTone } from '../core/format';
import { Icon } from './icon';
import { IconName } from './icons';

const TONE_ICONS: Record<Tone, IconName> = { good: 'check_circle', warn: 'warning', bad: 'error', active: 'sync', neutral: 'pending' };

/** A small coloured label for a run or board status. Icon and text always say it too: colour is never the only signal. */
@Component({
  selector: 'app-status-chip',
  imports: [Icon],
  changeDetection: ChangeDetectionStrategy.OnPush,
  template: `<span class="chip" [class]="tone()"><app-icon [name]="icon()" [size]="14" [class.spin]="tone() === 'active'" />{{ text() }}</span>`,
  styles: `
    .chip {
      display: inline-flex; align-items: center; gap: .3rem; padding: .1rem .55rem .1rem .4rem; border-radius: 999px;
      font-size: 12px; font-weight: 600; white-space: nowrap; line-height: 1.5;
    }
    .good { background: var(--good-bg); color: var(--good); }
    .warn { background: var(--warn-bg); color: var(--warn); }
    .bad { background: var(--danger-bg); color: var(--danger); }
    .active { background: var(--info-bg); color: var(--info); }
    .neutral { background: var(--neutral-bg); color: var(--neutral); }
    .spin { animation: spin 1.4s linear infinite; }
    @keyframes spin { to { transform: rotate(360deg); } }
    @media (prefers-reduced-motion: reduce) { .spin { animation: none; } }
  `,
})
export class StatusChip {
  readonly status = input.required<string>();
  readonly label = input<string | null>(null);
  protected readonly tone = computed(() => runTone(this.status()));
  protected readonly icon = computed(() => TONE_ICONS[this.tone()]);
  protected readonly text = computed(() => this.label() ?? RUN_STATUS_LABELS[this.status()] ?? this.status());
}
