import { HttpErrorResponse } from '@angular/common/http';
import { ChangeDetectionStrategy, Component, DestroyRef, WritableSignal, computed, inject, signal } from '@angular/core';
import { takeUntilDestroyed } from '@angular/core/rxjs-interop';
import { MatButtonModule } from '@angular/material/button';
import { RouterLink } from '@angular/router';
import { Observable, switchMap, takeWhile, timer } from 'rxjs';
import { AiApi } from '../../core/api/ai-api';
import { DiscoveryApi, SchedulerApi } from '../../core/api/discovery-api';
import { ProfileApi } from '../../core/api/profile-api';
import { mapHttpError } from '../../core/error-mapper';
import { RECOMMENDATION_LABELS, formatInZone, formatUsd, scoreTone, timeAgo } from '../../core/format';
import { AiStatus, AiUsage, AnalysisSummary, DiscoveryRunSummary, JobSummary, PageDto, ScheduleView, WatchlistEntry } from '../../core/models';
import { NotificationService } from '../../core/notification.service';
import { SystemStatusService } from '../../core/system-status.service';
import { CompanyBadge } from '../../shared/company-badge';
import { Icon } from '../../shared/icon';
import { IconName } from '../../shared/icons';
import { ScoreRing } from '../../shared/score-ring';
import { StatusChip } from '../../shared/status-chip';

type GatewayState = 'checking' | 'up' | 'down';

/** A value that is still loading (undefined), could not be read (null), or is there. */
type Loaded<T> = T | null | undefined;

export function greeting(hour: number): string {
  return hour < 5 || hour >= 17 ? 'Good evening' : hour < 12 ? 'Good morning' : 'Good afternoon';
}

/**
 * What is new and what needs you. Every number is read from the services when the page opens; one that cannot be read
 * shows a dash, and the rest of the page still works. Nothing here is estimated.
 */
@Component({
  selector: 'app-dashboard',
  changeDetection: ChangeDetectionStrategy.OnPush,
  imports: [RouterLink, MatButtonModule, CompanyBadge, Icon, ScoreRing, StatusChip],
  templateUrl: './dashboard.html',
  styleUrl: './dashboard.scss',
})
export class Dashboard {
  private readonly gateway = inject(SystemStatusService);
  private readonly discovery = inject(DiscoveryApi);
  private readonly scheduler = inject(SchedulerApi);
  private readonly ai = inject(AiApi);
  private readonly profile = inject(ProfileApi);
  private readonly notifications = inject(NotificationService);
  private readonly destroyRef = inject(DestroyRef);

  protected readonly state = signal<GatewayState>('checking');
  private readonly runStarted = signal(false);
  protected readonly running = computed(() => this.runStarted() || this.runs()?.[0]?.status === 'RUNNING');
  private readonly name = signal<Loaded<string>>(undefined);
  private readonly newJobs = signal<Loaded<number>>(undefined);
  private readonly openJobs = signal<Loaded<number>>(undefined);
  private readonly strong = signal<Loaded<number>>(undefined);
  private readonly watchlist = signal<Loaded<readonly WatchlistEntry[]>>(undefined);
  private readonly schedules = signal<Loaded<readonly ScheduleView[]>>(undefined);
  private readonly aiStatus = signal<Loaded<AiStatus>>(undefined);
  protected readonly top = signal<Loaded<readonly AnalysisSummary[]>>(undefined);
  protected readonly runs = signal<Loaded<readonly DiscoveryRunSummary[]>>(undefined);
  protected readonly usage = signal<Loaded<AiUsage>>(undefined);

  protected readonly hello = computed(() => {
    const first = this.name()?.trim().split(/\s+/)[0];
    return greeting(new Date().getHours()) + (first ? `, ${first}` : '');
  });
  protected readonly lastRun = computed(() => {
    const r = this.runs()?.[0];
    if (!r) return this.runs() ? 'Discovery has not run yet.' : '';
    return r.status === 'RUNNING' ? 'Discovery is running now.' : `Last run ${timeAgo(r.startedAt)} found ${r.jobsNew} new job${r.jobsNew === 1 ? '' : 's'}.`;
  });
  protected readonly nextRun = computed(() => {
    const next = this.schedules()?.find((s) => s.enabled && s.nextRunAt);
    return next ? `Next run ${formatInZone(next.nextRunAt, next.timezone)}.` : this.schedules() ? 'Automatic runs are switched off.' : '';
  });

  protected readonly numbers = computed<{ label: string; value: Loaded<number>; hint: string; icon: IconName; link: string; tone: string }[]>(() => {
    const companies = this.watchlist()?.filter((c) => c.enabled);
    const failing = companies?.filter((c) => c.lastStatus === 'FAILED').length ?? 0;
    return [
      { label: 'New jobs', value: this.newJobs(), hint: 'in the last 24 hours', icon: 'travel_explore', link: '/job-discovery', tone: 'info' },
      { label: 'Strong matches', value: this.strong(), hint: 'score 75 or more', icon: 'verified', link: '/recommendations', tone: 'good' },
      { label: 'Waiting for analysis', value: this.from(this.aiStatus(), (s) => s.pending), hint: this.aiStatus()?.failed ? `${this.aiStatus()?.failed} failed` : 'in the AI queue', icon: 'hourglass_top', link: '/recommendations', tone: 'warn' },
      { label: 'Companies watched', value: this.from(companies, (c) => c.length), hint: failing ? `${failing} could not be read` : 'all readable', icon: 'apartment', link: '/watchlist', tone: 'you' },
    ];
  });

  protected readonly pipeline = computed<{ label: string; value: Loaded<number>; planned?: boolean }[]>(() => [
    { label: 'Read in the last run', value: this.from(this.runs(), (r) => r[0]?.jobsFetched ?? 0) },
    { label: 'Open jobs that fit', value: this.openJobs() },
    { label: 'Analysed', value: this.from(this.aiStatus(), (s) => s.done) },
    { label: 'Resume ready', value: null, planned: true },
    { label: 'Approved', value: null, planned: true },
    { label: 'Applied', value: null, planned: true },
  ]);

  protected readonly spentPercent = computed(() => {
    const u = this.usage();
    return u && u.budgetUsd > 0 ? Math.min(100, (u.spentUsd / u.budgetUsd) * 100) : 0;
  });

  protected readonly ago = timeAgo;
  protected readonly usd = formatUsd;
  protected readonly tone = scoreTone;

  constructor() {
    this.refresh();
  }

  protected label(recommendation: string | null): string {
    return RECOMMENDATION_LABELS[recommendation ?? ''] ?? '';
  }

  protected runText(r: DiscoveryRunSummary): string {
    const failed = r.companiesFailed ? `, ${r.companiesFailed} board${r.companiesFailed === 1 ? '' : 's'} failed` : '';
    return `${r.jobsFetched} read, ${r.jobsNew} new${failed}`;
  }

  protected refresh(): void {
    this.state.set('checking');
    this.gateway
      .gatewayHealth()
      .pipe(takeUntilDestroyed(this.destroyRef))
      .subscribe({ next: (h) => this.state.set(h.status === 'UP' ? 'up' : 'down'), error: () => this.state.set('down') });

    const total = (p: PageDto<JobSummary | AnalysisSummary>) => p.totalItems;
    this.read(this.profile.getProfile(true), this.name, (p) => p.fullName);
    this.read(this.discovery.jobs({ newSinceDays: 1, size: 1 }, true), this.newJobs, total);
    this.read(this.discovery.jobs({ size: 1 }, true), this.openJobs, total);
    this.read(this.discovery.watchlist(true), this.watchlist, (w) => w);
    this.read(this.discovery.runs(0, 4, true), this.runs, (r) => r.items);
    this.read(this.scheduler.schedules(true), this.schedules, (s) => s);
    this.read(this.ai.analyses({ status: 'DONE', minScore: 75, size: 1 }), this.strong, total);
    this.read(this.ai.analyses({ status: 'DONE', minScore: 55, sort: 'score,desc', size: 5 }), this.top, (a) => a.items);
    this.read(this.ai.status(), this.aiStatus, (s) => s);
    this.read(this.ai.usage(), this.usage, (u) => u);
  }

  /** Starts a run, waits for it to finish, then reads every number again. */
  protected startRun(): void {
    this.runStarted.set(true);
    this.discovery
      .startRun()
      .pipe(
        switchMap((run) => timer(2000, 2000).pipe(switchMap(() => this.discovery.run(run.id)))),
        takeWhile((d) => d.run.status === 'RUNNING', true),
        takeUntilDestroyed(this.destroyRef),
      )
      .subscribe({
        next: ({ run }) => {
          if (run.status === 'RUNNING') return;
          this.runStarted.set(false);
          if (run.status === 'SUCCEEDED') this.notifications.show('success', `Discovery finished: ${run.jobsNew} new job${run.jobsNew === 1 ? '' : 's'}.`);
          else this.notifications.show('warning', run.message ?? 'Discovery did not finish completely. System Logs has the details.', run.correlationId ?? undefined);
          this.refresh();
        },
        error: (e: unknown) => {
          this.runStarted.set(false);
          // Only a refusal (409: a run is already going) is explained here; other failures already raised a toast.
          if (e instanceof HttpErrorResponse && e.status === 409) this.notifications.show('warning', mapHttpError(e).message);
        },
      });
  }

  private read<T, V>(source: Observable<T>, target: WritableSignal<Loaded<V>>, pick: (value: T) => V | null): void {
    source.pipe(takeUntilDestroyed(this.destroyRef)).subscribe({ next: (v) => target.set(pick(v)), error: () => target.set(null) });
  }

  /** Keeps "loading" and "could not be read" apart while taking one number out of a value. */
  private from<T>(value: Loaded<T>, pick: (value: T) => number): Loaded<number> {
    return value === undefined || value === null ? (value as null | undefined) : pick(value);
  }
}
