import { ChangeDetectionStrategy, Component, computed, input } from '@angular/core';
import { scoreTone } from '../core/format';

/** A match score in a ring that fills up to the score. Green from 75, amber from 55, red below (same limits as the service). */
@Component({
  selector: 'app-score-ring',
  changeDetection: ChangeDetectionStrategy.OnPush,
  host: {
    role: 'img',
    '[class]': 'tone()',
    '[style.--size.px]': 'size()',
    '[style.--p]': 'score() ?? 0',
    '[attr.aria-label]': 'score() === null ? "No score yet" : "Score " + score() + " out of 100"',
  },
  template: `<span>{{ score() ?? '–' }}</span>`,
  styles: `
    :host {
      --c: var(--text-faint);
      flex: none; display: inline-grid; place-items: center; width: var(--size); height: var(--size); border-radius: 50%;
      background: conic-gradient(var(--c) calc(var(--p) * 1%), var(--track) 0);
    }
    span {
      display: grid; place-items: center; width: 80%; height: 80%; border-radius: 50%; background: var(--surface); color: var(--text);
      font-size: calc(var(--size) * .31); font-weight: 650; font-variant-numeric: tabular-nums; line-height: 1;
    }
    :host(.good) { --c: var(--good-fill); }
    :host(.warn) { --c: var(--warn-fill); }
    :host(.bad) { --c: var(--danger-fill); }
  `,
})
export class ScoreRing {
  readonly score = input.required<number | null>();
  readonly size = input(40);
  protected readonly tone = computed(() => scoreTone(this.score()));
}
