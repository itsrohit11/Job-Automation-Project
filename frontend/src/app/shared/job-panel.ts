import { DatePipe } from '@angular/common';
import { HttpErrorResponse } from '@angular/common/http';
import { ChangeDetectionStrategy, Component, booleanAttribute, computed, effect, inject, input, output, signal } from '@angular/core';
import { MatButtonModule } from '@angular/material/button';
import { EMPTY, Observable, Subject, Subscription, catchError, startWith, switchMap, takeWhile, timer } from 'rxjs';
import { AiApi } from '../core/api/ai-api';
import { DiscoveryApi } from '../core/api/discovery-api';
import { mapHttpError } from '../core/error-mapper';
import { RECOMMENDATION_LABELS, WORK_MODE_LABELS, safeHttpUrl, scoreTone, timeAgo } from '../core/format';
import { JobMark, JobMarks } from '../core/job-marks.service';
import { AnalysisDetail, AnalysisSummary, JobDetail } from '../core/models';
import { NotificationService } from '../core/notification.service';
import { AnalysisView } from './analysis-view';
import { CompanyBadge } from './company-badge';
import { Icon } from './icon';
import { ScoreRing } from './score-ring';

const POLL_MS = 5000;

/**
 * Everything about one job: facts, actions, the AI's findings and the description. Used next to the list on
 * Recommendations and on the Job Details page. The description comes from a third party and is only shown as plain text.
 */
@Component({
  selector: 'app-job-panel',
  imports: [AnalysisView, CompanyBadge, DatePipe, Icon, MatButtonModule, ScoreRing],
  changeDetection: ChangeDetectionStrategy.OnPush,
  template: `
    @if (failed()) {
      <p class="error-box" role="alert">This job could not be loaded. It may have been removed.</p>
    } @else if (detail(); as d) {
      <header>
        <app-company-badge [name]="d.job.companyName" [size]="48" />
        <div class="main">
          @if (pageTitle()) { <h1 class="title">{{ d.job.title }}</h1> } @else { <h2 class="title">{{ d.job.title }}</h2> }
          <p class="facts">
            <span><app-icon name="apartment" [size]="16" />{{ d.job.companyName }}</span>
            @if (d.job.location) { <span><app-icon name="location_on" [size]="16" />{{ d.job.location }}</span> }
            @if (mode()) { <span><app-icon name="work" [size]="16" />{{ mode() }}</span> }
            @if (d.job.employmentType) { <span><app-icon name="badge" [size]="16" />{{ d.job.employmentType }}</span> }
            <span [title]="d.job.firstSeenAt | date: 'medium'"><app-icon name="schedule" [size]="16" />Found {{ ago(d.job.firstSeenAt) }}</span>
          </p>
          @if (d.job.status === 'CLOSED') {
            <p class="closed"><span class="tag warn">No longer listed{{ d.closedAt ? ' since ' + (d.closedAt | date: 'mediumDate') : '' }}</span></p>
          }
          <div class="buttons">
            @if (applyUrl(); as url) {
              <a mat-flat-button [href]="url" target="_blank" rel="noopener noreferrer"><app-icon name="open_in_new" />Open on the company's site</a>
            }
            <button mat-stroked-button type="button" class="mark" [attr.aria-pressed]="mark() === 'shortlisted'" (click)="toggleMark('shortlisted')">
              <app-icon [name]="mark() === 'shortlisted' ? 'bookmark_filled' : 'bookmark'" />{{ mark() === 'shortlisted' ? 'Shortlisted' : 'Shortlist' }}
            </button>
            <button mat-stroked-button type="button" class="mark" [attr.aria-pressed]="mark() === 'skipped'" (click)="toggleMark('skipped')">
              <app-icon name="block" />{{ mark() === 'skipped' ? 'Skipped' : 'Skip' }}
            </button>
          </div>
        </div>
        @if (analysis()?.result; as r) {
          <div class="score">
            <app-score-ring [score]="r.score" [size]="76" />
            <span class="tag" [class]="tone()">{{ label() }}</span>
          </div>
        }
      </header>

      <div class="body">
        @switch (analysisState()) {
          @case ('ready') { @if (analysis(); as an) { <app-analysis-view [detail]="an" /> } }
          @case ('loading') { <span class="skeleton" style="height: 90px"></span> }
          @case ('none') {
            <div class="ask">
              <span>This job has not been analysed yet. It uses a little of your monthly Claude budget.</span>
              <button mat-stroked-button type="button" (click)="analyse()">Analyse this job</button>
            </div>
          }
          @case ('unavailable') { <p class="muted">The AI analysis service is not running (it needs <code>ANTHROPIC_API_KEY</code> in the <code>.env</code> file).</p> }
        }

        <section>
          @if (pageTitle()) { <h2>Description</h2> } @else { <h3>Description</h3> }
          @if (d.description) {
            <div class="description">{{ d.description }}</div>
          } @else {
            <p class="muted">The board did not provide a description.</p>
          }
        </section>

        <footer>
          @if (d.job.matchedRole) {
            <p>
              <strong>Why it was kept:</strong> the title matches your role {{ d.job.matchedRole }}@if (d.job.matchedSkills.length) { and it mentions {{ d.job.matchedSkills.join(', ') }}}.
            </p>
          }
          @for (l of d.listings; track l.externalId) {
            <p>Seen on {{ l.source }}, board <code>{{ l.boardToken }}</code>, posting <code>{{ l.externalId }}</code>, last {{ l.lastSeenAt | date: 'medium' }}</p>
          }
          @if (d.job.postedAt) { <p>Posted {{ d.job.postedAt | date: 'mediumDate' }}</p> }
          @if (analysis(); as an) {
            <div class="analysed">
              @if (an.analysis.completedAt) { <span>Analysed {{ ago(an.analysis.completedAt) }} by {{ an.modelId }}</span> }
              @if (an.analysis.status !== 'PENDING') {
                <button type="button" class="plain" (click)="again(an.analysis.id)" title="Analyse again (costs a little again)"><app-icon name="replay" [size]="15" />Analyse again</button>
              }
            </div>
          }
        </footer>
      </div>
    } @else {
      <div class="loading" aria-hidden="true">
        <span class="skeleton" style="height: 26px; width: 55%"></span><span class="skeleton" style="height: 16px; width: 75%"></span>
        <span class="skeleton" style="height: 38px; width: 45%"></span><span class="skeleton" style="height: 200px"></span>
      </div>
      <span class="visually-hidden" role="status">Loading the job</span>
    }
  `,
  styles: `
    :host { display: block; }
    .error-box { margin: 20px; }
    .loading { display: grid; gap: 14px; padding: 26px 28px; }
    header { display: flex; gap: 18px; align-items: flex-start; padding: 24px 28px; border-bottom: 1px solid var(--border); }
    .main { flex: 1; min-width: 0; }
    .title { margin: 0; font-size: 21px; font-weight: 650; letter-spacing: -.015em; line-height: 1.3; }
    .facts { display: flex; flex-wrap: wrap; gap: 4px 16px; margin: 6px 0 0; color: var(--text-muted); span { display: inline-flex; align-items: center; gap: 5px; } app-icon { color: var(--text-faint); } }
    .closed { margin: 10px 0 0; }
    .buttons { display: flex; flex-wrap: wrap; gap: 8px; margin-top: 16px; }
    .mark[aria-pressed='true'] { background: var(--brand-soft); --mat-button-outlined-label-text-color: var(--brand-ink); --mat-button-outlined-outline-color: transparent; }
    .score { flex: none; display: flex; flex-direction: column; align-items: center; gap: 8px; }
    .body { display: flex; flex-direction: column; gap: 24px; padding: 24px 28px; }
    .body h2, .body h3 { margin: 0 0 8px; font-size: 13px; font-weight: 600; color: var(--text-muted); }
    .ask { display: flex; flex-wrap: wrap; gap: 12px; align-items: center; justify-content: space-between; padding: 14px 16px; border-radius: 10px; background: var(--surface-2); border: 1px solid var(--border); }
    .description { white-space: pre-wrap; overflow-wrap: anywhere; max-width: 75ch; line-height: 1.6; }
    footer { padding-top: 16px; border-top: 1px solid var(--border); color: var(--text-muted); font-size: 13px; p { margin: 0 0 4px; overflow-wrap: anywhere; } }
    .analysed { display: flex; flex-wrap: wrap; gap: 8px; align-items: center; justify-content: space-between; margin-top: 12px; }
    @media (max-width: 640px) {
      header { flex-wrap: wrap; padding: 18px; > app-company-badge { display: none; } }
      .main { flex: 1 1 100%; }
      .score { flex-direction: row; }
      .body { padding: 18px; }
    }
  `,
})
export class JobPanel {
  private readonly api = inject(DiscoveryApi);
  private readonly ai = inject(AiApi);
  private readonly marks = inject(JobMarks);
  private readonly notifications = inject(NotificationService);

  readonly jobId = input.required<string>();
  /** True where the job is the whole page: its title is then the page's main heading. */
  readonly pageTitle = input(false, { transform: booleanAttribute });
  /** The analysis was queued again, or a waiting one finished: a list next to the panel should reload. */
  readonly changed = output<void>();

  protected readonly detail = signal<JobDetail | null>(null);
  protected readonly failed = signal(false);
  protected readonly analysis = signal<AnalysisDetail | null>(null);
  protected readonly analysisState = signal<'loading' | 'none' | 'unavailable' | 'ready'>('loading');

  protected readonly mode = computed(() => WORK_MODE_LABELS[this.detail()?.job.workMode ?? 'UNKNOWN'] ?? '');
  protected readonly applyUrl = computed(() => safeHttpUrl(this.detail()?.job.applyUrl));
  protected readonly tone = computed(() => scoreTone(this.analysis()?.result?.score));
  protected readonly label = computed(() => RECOMMENDATION_LABELS[this.analysis()?.result?.recommendation ?? ''] ?? '');
  protected readonly mark = computed(() => this.marks.of(this.jobId()));
  protected readonly ago = timeAgo;

  private readonly reloadAnalysis$ = new Subject<void>();

  constructor() {
    effect((onCleanup) => {
      const id = this.jobId();
      this.detail.set(null);
      this.failed.set(false);
      this.analysis.set(null);
      this.analysisState.set('loading');
      const subs = new Subscription();
      subs.add(this.api.job(id).subscribe({ next: (d) => this.detail.set(d), error: () => this.failed.set(true) }));
      subs.add(this.watchAnalysis(id));
      onCleanup(() => subs.unsubscribe());
    });
  }

  /** Reads the analysis; while it is still waiting in the queue, looks again every few seconds. */
  private watchAnalysis(jobId: string): Subscription {
    return this.reloadAnalysis$
      .pipe(
        startWith(undefined),
        switchMap(() =>
          timer(0, POLL_MS).pipe(
            switchMap(() => this.ai.byJob(jobId)),
            takeWhile((a) => a.analysis.status === 'PENDING', true),
            catchError((e: unknown) => {
              this.analysisState.set(e instanceof HttpErrorResponse && e.status === 404 ? 'none' : 'unavailable');
              return EMPTY;
            }),
          ),
        ),
      )
      .subscribe((a) => {
        const finished = this.analysis()?.analysis.status === 'PENDING' && a.analysis.status !== 'PENDING';
        this.analysis.set(a);
        this.analysisState.set('ready');
        if (finished) this.changed.emit();
      });
  }

  protected toggleMark(mark: JobMark): void {
    const job = this.detail()?.job;
    if (job) this.marks.toggle(mark, { jobId: job.id, title: job.title, company: job.companyName });
  }

  protected analyse(): void {
    this.queue(this.ai.analyse(this.jobId()), 'Queued. The score appears here in a few seconds.');
  }

  protected again(analysisId: string): void {
    this.queue(this.ai.requeue(analysisId), 'Queued again. The new score appears here in a few seconds.');
  }

  private queue(request: Observable<AnalysisSummary>, message: string): void {
    request.subscribe({
      next: () => {
        this.notifications.show('success', message);
        this.reloadAnalysis$.next();
        this.changed.emit();
      },
      error: (e: unknown) => {
        // Only a refusal (409) is explained here; other failures already raised a toast.
        if (e instanceof HttpErrorResponse && e.status === 409) this.notifications.show('warning', mapHttpError(e).message);
      },
    });
  }
}
