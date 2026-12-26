import { ChangeDetectionStrategy, Component, computed, input } from '@angular/core';
import { AnalysisDetail, SkillEvidence } from '../core/models';
import { Icon } from './icon';

/**
 * The reasons behind a score (the score itself is shown by the job panel around it). Everything comes from a language
 * model or from a job posting, so it is only ever shown as text (interpolation), never as HTML.
 */
@Component({
  selector: 'app-analysis-view',
  imports: [Icon],
  changeDetection: ChangeDetectionStrategy.OnPush,
  template: `
    @let a = detail().analysis;
    @let r = detail().result;
    @if (r) {
      <section>
        <h3>Summary</h3>
        <p class="summary">{{ r.summary }}</p>
      </section>

      <section>
        <h3>What the job asks for</h3>
        @if (r.requiredSkills.length === 0) {
          <p class="muted">The posting lists no clear requirements.</p>
        } @else {
          <ul class="skills">
            @for (s of r.requiredSkills; track s.skill) {
              <li>
                <span class="tag" [class]="tone(s)">{{ evidenceLabel(s) }}</span>
                <span class="skill">
                  <strong>{{ s.skill }}</strong>
                  <span class="muted">{{ evidence(s) }}</span>
                </span>
              </li>
            }
          </ul>
        }
      </section>

      @if (r.niceToHave.length) {
        <section>
          <h3>Nice to have</h3>
          <ul class="chips">
            @for (s of r.niceToHave; track s.skill) { <li class="tag" [class]="tone(s)">{{ s.skill }}: {{ evidenceLabel(s).toLowerCase() }}</li> }
          </ul>
        </section>
      }

      <div class="columns">
        <section>
          <h3>Fit</h3>
          <p>Seniority: <strong>{{ seniority() }}</strong>@if (r.yearsRequired > 0) { <span class="muted"> (asks for {{ r.yearsRequired }}+ years)</span> }</p>
          <p>Location: <strong>{{ location() }}</strong></p>
        </section>
        @if (r.redFlags.length) {
          <section>
            <h3>Watch out for</h3>
            <ul class="flags">
              @for (f of r.redFlags; track f) { <li><app-icon name="warning" [size]="17" />{{ f }}</li> }
            </ul>
          </section>
        }
        @if (r.atsKeywords.length) {
          <section>
            <h3>Resume keywords</h3>
            <ul class="chips">
              @for (k of r.atsKeywords; track k) { <li class="keyword">{{ k }}</li> }
            </ul>
          </section>
        }
      </div>

      <details>
        <summary>How this score is worked out</summary>
        <p class="muted">
          The app calculates it from the findings above: required skills 60, nice to have 10, seniority and years 20, location 10, minus 4 for each concern.
          Skills the AI claimed but your profile does not show are removed first. Confidence {{ r.confidence.toLowerCase() }}, prompt version {{ detail().promptVersion }}.
        </p>
      </details>
    } @else if (a.status === 'PENDING') {
      <p class="muted">Waiting to be analysed@if (a.errorMessage) { ({{ a.errorMessage }}) }. The result appears here by itself.</p>
    } @else if (a.status === 'FAILED') {
      <p class="error-box" role="alert">The analysis failed: {{ a.errorMessage || a.errorCode }}</p>
    }
  `,
  styles: `
    :host { display: flex; flex-direction: column; gap: 22px; }
    h3 { margin: 0 0 8px; font-size: 13px; font-weight: 600; color: var(--text-muted); }
    p { margin: 0; }
    ul { list-style: none; margin: 0; padding: 0; }
    .summary { max-width: 70ch; font-size: 15px; line-height: 1.6; }
    .skills { display: grid; grid-template-columns: repeat(auto-fill, minmax(270px, 1fr)); gap: 8px; }
    .skills li { display: flex; gap: 12px; align-items: flex-start; padding: 10px 12px; border: 1px solid var(--border); border-radius: 10px; background: var(--surface-2); }
    .skills .tag { flex: none; min-width: 84px; justify-content: center; height: 22px; padding: 0 8px; }
    .skill { display: flex; flex-direction: column; min-width: 0; line-height: 1.45; strong { font-weight: 600; } .muted { font-size: 13px; overflow-wrap: anywhere; } }
    .columns { display: grid; grid-template-columns: repeat(auto-fit, minmax(210px, 1fr)); gap: 22px; }
    .chips { display: flex; flex-wrap: wrap; gap: 6px; }
    .keyword { padding: 3px 10px; border-radius: 8px; background: var(--brand-soft); color: var(--brand-ink); font-size: 13px; font-weight: 500; }
    .flags li { display: flex; gap: 8px; align-items: flex-start; margin-bottom: 4px; app-icon { color: var(--warn); margin-top: 2px; } }
    details { summary { cursor: pointer; font-weight: 500; color: var(--text-muted); width: fit-content; &:hover { color: var(--text); } } p { margin-top: 6px; max-width: 75ch; font-size: 13px; } }
  `,
})
export class AnalysisView {
  readonly detail = input.required<AnalysisDetail>();

  protected readonly seniority = computed(() => ({ UNDER: 'below what they ask', MATCH: 'matches', OVER: 'above what they ask' })[this.detail().result?.seniorityFit ?? 'MATCH']);
  protected readonly location = computed(() => ({ MATCH: 'fits', MISMATCH: 'does not fit', UNKNOWN: 'unclear' })[this.detail().result?.locationFit ?? 'UNKNOWN']);

  protected tone(s: SkillEvidence): string {
    return s.evidence === 'STRONG' ? 'good' : s.evidence === 'PARTIAL' ? 'warn' : '';
  }

  protected evidenceLabel(s: SkillEvidence): string {
    return s.evidence === 'STRONG' ? 'You have it' : s.evidence === 'PARTIAL' ? 'Partly' : 'Missing';
  }

  protected evidence(s: SkillEvidence): string {
    if (!s.verified) return 'The AI claimed this, but your profile does not show it';
    return s.candidateEvidence ? `Your profile: ${s.candidateEvidence}` : 'Not in your profile';
  }
}
