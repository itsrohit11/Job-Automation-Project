import { ChangeDetectionStrategy, Component, DestroyRef, OnInit, computed, inject, input, signal } from '@angular/core';
import { takeUntilDestroyed } from '@angular/core/rxjs-interop';
import { MatProgressBarModule } from '@angular/material/progress-bar';
import { RouterLink } from '@angular/router';
import { EMPTY, Subject, catchError, expand, forkJoin, interval, of, startWith, switchMap } from 'rxjs';
import { AiApi } from '../../core/api/ai-api';
import { DiscoveryApi } from '../../core/api/discovery-api';
import { formatUsd, timeAgo } from '../../core/format';
import { JobMarks } from '../../core/job-marks.service';
import { AiStatus, AiUsage, AnalysisQuery, AnalysisSummary, JobSummary } from '../../core/models';
import { Icon } from '../../shared/icon';
import { JobPanel } from '../../shared/job-panel';
import { ScoreRing } from '../../shared/score-ring';
import { filterRows, shortlistRow, toRow } from './recommendations-model';

/** The most the services return in one page. */
const PAGE = 100;
/** Places and work modes are read for at most this many pages of jobs. */
const JOB_PAGES = 5;

/**
 * Jobs ranked by how well they fit your profile: the list on the left, the chosen job on the right. The choice is in the
 * address (?job=…), so Back, reload and bookmarks work. In a narrow window the job covers the list.
 */
@Component({
  selector: 'app-recommendations',
  imports: [RouterLink, MatProgressBarModule, Icon, JobPanel, ScoreRing],
  changeDetection: ChangeDetectionStrategy.OnPush,
  templateUrl: './recommendations.html',
  styleUrl: './recommendations.scss',
})
export class Recommendations implements OnInit {
  private readonly api = inject(AiApi);
  private readonly discovery = inject(DiscoveryApi);
  private readonly marks = inject(JobMarks);
  private readonly destroyRef = inject(DestroyRef);

  /** Bound from the query parameter ?job=. */
  readonly job = input<string>();

  // Asked of the service
  protected readonly status = signal<NonNullable<AnalysisQuery['status']>>('DONE');
  protected readonly sort = signal('score,desc');
  protected readonly goodScore = signal(false);
  // Applied to the loaded list
  protected readonly text = signal('');
  protected readonly remote = signal(false);
  protected readonly recent = signal(false);
  protected readonly shortlist = signal(false);

  private readonly analyses = signal<readonly AnalysisSummary[]>([]);
  private readonly jobs = signal<ReadonlyMap<string, JobSummary>>(new Map());
  private readonly pagesLoaded = signal(0);
  protected readonly total = signal(0);
  protected readonly loading = signal(true);
  protected readonly loadFailed = signal(false);
  protected readonly usage = signal<AiUsage | null>(null);
  protected readonly aiStatus = signal<AiStatus | null>(null);
  protected readonly unavailable = signal(false);

  private readonly allRows = computed(() => this.analyses().map((a) => toRow(a, this.jobs().get(a.jobId))));
  protected readonly rows = computed(() => {
    const source = this.shortlist() ? this.shortlistRows() : this.allRows();
    return filterRows(source, { text: this.text(), remote: this.remote(), recent: this.recent() });
  });
  private readonly shortlistRows = computed(() => {
    const loaded = new Map(this.allRows().map((r) => [r.jobId, r]));
    return this.marks.shortlisted().map((m) => shortlistRow(m, loaded, this.jobs().get(m.jobId)));
  });
  protected readonly more = computed(() => !this.shortlist() && this.analyses().length < this.total());
  protected readonly filtered = computed(() => !!this.text().trim() || this.remote() || this.recent() || this.goodScore() || this.shortlist());
  /** The job on the right: the one in the address, else the first in the list. */
  protected readonly selected = computed(() => this.job() ?? this.rows()[0]?.jobId ?? null);

  private readonly load$ = new Subject<number>();

  protected readonly ago = timeAgo;
  protected readonly usd = formatUsd;

  ngOnInit(): void {
    this.load$
      .pipe(
        startWith(0),
        switchMap((page) => {
          this.loading.set(true);
          this.loadFailed.set(false);
          return this.api.analyses({ status: this.status(), minScore: this.goodScore() ? 55 : undefined, sort: this.sort(), page, size: PAGE }).pipe(
            catchError(() => {
              this.loadFailed.set(true);
              return of(null);
            }),
          );
        }),
        takeUntilDestroyed(this.destroyRef),
      )
      .subscribe((result) => {
        this.loading.set(false);
        if (!result) return;
        this.analyses.update((old) => (result.page === 0 ? result.items : [...old, ...result.items]));
        this.pagesLoaded.set(result.page + 1);
        this.total.set(result.totalItems);
      });

    // Places and work modes come from the job service. Without them the list still works, only with less detail.
    const jobPage = (page: number) => this.discovery.jobs({ status: 'ALL', size: PAGE, page }, true).pipe(catchError(() => EMPTY));
    jobPage(0)
      .pipe(
        expand((p) => (p.page + 1 < Math.min(p.totalPages, JOB_PAGES) ? jobPage(p.page + 1) : EMPTY)),
        takeUntilDestroyed(this.destroyRef),
      )
      .subscribe((p) => this.jobs.update((known) => new Map([...known, ...p.items.map((j) => [j.id, j] as const)])));

    // The spending and the queue counts refresh every 15 seconds while the screen is open.
    interval(15000)
      .pipe(startWith(0), switchMap(() => forkJoin({ usage: this.api.usage(), status: this.api.status() }).pipe(catchError(() => of(null)))), takeUntilDestroyed(this.destroyRef))
      .subscribe((r) => {
        this.unavailable.set(r === null);
        if (r) {
          this.usage.set(r.usage);
          this.aiStatus.set(r.status);
        }
      });
  }

  protected reload(): void {
    this.load$.next(0);
  }

  protected loadMore(): void {
    this.load$.next(this.pagesLoaded());
  }

  protected setStatus(value: string): void {
    this.status.set(value as NonNullable<AnalysisQuery['status']>);
    this.reload();
  }

  protected setSort(value: string): void {
    this.sort.set(value);
    this.reload();
  }

  protected toggleGoodScore(): void {
    this.goodScore.update((v) => !v);
    this.reload();
  }

  protected clearFilters(): void {
    this.text.set('');
    this.remote.set(false);
    this.recent.set(false);
    this.shortlist.set(false);
    if (this.goodScore()) this.toggleGoodScore();
  }

  protected markOf(jobId: string): string | null {
    return this.marks.of(jobId);
  }
}
