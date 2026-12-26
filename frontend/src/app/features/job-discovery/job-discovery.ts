import { DatePipe } from '@angular/common';
import { HttpErrorResponse } from '@angular/common/http';
import { ChangeDetectionStrategy, Component, DestroyRef, OnInit, inject, signal } from '@angular/core';
import { takeUntilDestroyed } from '@angular/core/rxjs-interop';
import { FormControl, FormGroup, ReactiveFormsModule } from '@angular/forms';
import { MatButtonModule } from '@angular/material/button';
import { MatCheckboxModule } from '@angular/material/checkbox';
import { MatFormFieldModule } from '@angular/material/form-field';
import { MatInputModule } from '@angular/material/input';
import { MatPaginatorModule, PageEvent } from '@angular/material/paginator';
import { MatProgressBarModule } from '@angular/material/progress-bar';
import { MatSelectModule } from '@angular/material/select';
import { MatTableModule } from '@angular/material/table';
import { RouterLink } from '@angular/router';
import { Subject, catchError, debounceTime, interval, of, startWith, switchMap, takeWhile } from 'rxjs';
import { DiscoveryApi } from '../../core/api/discovery-api';
import { mapHttpError } from '../../core/error-mapper';
import { WORK_MODE_LABELS, timeAgo } from '../../core/format';
import { DiscoveryRunSummary, JobQuery, JobSummary, PageDto, WatchlistEntry } from '../../core/models';
import { NotificationService } from '../../core/notification.service';
import { CompanyBadge } from '../../shared/company-badge';
import { PageIcon } from '../../shared/page-icon';
import { Icon } from '../../shared/icon';

const DAY_MS = 86_400_000;

@Component({
  selector: 'app-job-discovery',
  imports: [
    DatePipe,
    ReactiveFormsModule,
    RouterLink,
    MatButtonModule,
    MatCheckboxModule,
    MatFormFieldModule,
    MatInputModule,
    MatPaginatorModule,
    MatProgressBarModule,
    MatSelectModule,
    MatTableModule,
    CompanyBadge,
    PageIcon,
    Icon,
  ],
  changeDetection: ChangeDetectionStrategy.OnPush,
  templateUrl: './job-discovery.html',
  styleUrl: './job-discovery.scss',
})
export class JobDiscovery implements OnInit {
  private readonly api = inject(DiscoveryApi);
  private readonly notifications = inject(NotificationService);
  private readonly destroyRef = inject(DestroyRef);

  protected readonly filters = new FormGroup({
    q: new FormControl('', { nonNullable: true }),
    status: new FormControl<'ACTIVE' | 'CLOSED' | 'ALL'>('ACTIVE', { nonNullable: true }),
    workMode: new FormControl('', { nonNullable: true }),
    companyId: new FormControl('', { nonNullable: true }),
    newOnly: new FormControl(false, { nonNullable: true }),
    sort: new FormControl('firstSeenAt,desc', { nonNullable: true }),
  });

  protected readonly sortOptions = [
    { value: 'firstSeenAt,desc', label: 'Newest found first' },
    { value: 'postedAt,desc', label: 'Newest posted first' },
    { value: 'companyName,asc', label: 'Company A–Z' },
    { value: 'title,asc', label: 'Title A–Z' },
  ];
  protected readonly workModes = [
    { value: '', label: 'Any work mode' },
    { value: 'REMOTE', label: 'Remote' },
    { value: 'HYBRID', label: 'Hybrid' },
    { value: 'ONSITE', label: 'On-site' },
  ];
  protected readonly ago = timeAgo;
  protected readonly columns = ['title', 'company', 'location', 'posted', 'found', 'match'];

  protected readonly data = signal<PageDto<JobSummary> | null>(null);
  protected readonly companies = signal<readonly WatchlistEntry[]>([]);
  protected readonly loading = signal(true);
  protected readonly loadFailed = signal(false);
  protected readonly page = signal(0);
  protected readonly pageSize = signal(20);
  protected readonly activeRun = signal<DiscoveryRunSummary | null>(null);
  protected readonly lastRun = signal<DiscoveryRunSummary | null>(null);

  private readonly reload$ = new Subject<void>();

  ngOnInit(): void {
    this.api.watchlist().pipe(takeUntilDestroyed(this.destroyRef)).subscribe({ next: (c) => this.companies.set(c), error: () => undefined });
    this.api.runs(0, 1).pipe(takeUntilDestroyed(this.destroyRef)).subscribe({ next: (r) => this.lastRun.set(r.items[0] ?? null), error: () => undefined });

    this.reload$
      .pipe(
        startWith(undefined),
        switchMap(() => {
          this.loading.set(true);
          this.loadFailed.set(false);
          return this.api.jobs(this.query()).pipe(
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
        if (result) this.data.set(result);
      });

    this.filters.valueChanges.pipe(debounceTime(300), takeUntilDestroyed(this.destroyRef)).subscribe(() => {
      this.page.set(0);
      this.reload$.next();
    });
  }

  protected query(): JobQuery {
    const f = this.filters.getRawValue();
    return {
      q: f.q.trim() || undefined,
      status: f.status,
      workMode: f.workMode || undefined,
      companyId: f.companyId || undefined,
      newSinceDays: f.newOnly ? 1 : undefined,
      sort: f.sort,
      page: this.page(),
      size: this.pageSize(),
    };
  }

  protected changePage(event: PageEvent): void {
    this.page.set(event.pageIndex);
    this.pageSize.set(event.pageSize);
    this.reload$.next();
  }

  protected isNew(job: JobSummary): boolean {
    return Date.now() - Date.parse(job.firstSeenAt) < DAY_MS;
  }

  protected modeLabel(job: JobSummary): string {
    return WORK_MODE_LABELS[job.workMode] ?? '';
  }

  protected startRun(): void {
    this.api.startRun().subscribe({
      next: (run) => {
        this.activeRun.set(run);
        this.watch(run.id);
      },
      error: (e: unknown) => {
        if (e instanceof HttpErrorResponse) this.notifications.show('warning', mapHttpError(e).message);
      },
    });
  }

  /** Polls the run every 2 seconds until it is no longer running, then refreshes the list. */
  private watch(id: string): void {
    interval(2000)
      .pipe(
        switchMap(() => this.api.run(id)),
        takeWhile((d) => d.run.status === 'RUNNING', true),
        takeUntilDestroyed(this.destroyRef),
      )
      .subscribe({
        next: (d) => {
          if (d.run.status === 'RUNNING') return;
          this.activeRun.set(null);
          this.lastRun.set(d.run);
          const kind = d.run.status === 'SUCCEEDED' ? 'success' : d.run.status === 'SKIPPED' ? 'warning' : 'error';
          const text =
            d.run.status === 'SUCCEEDED'
              ? `Discovery finished: ${d.run.jobsNew} new job${d.run.jobsNew === 1 ? '' : 's'}, ${d.run.jobsUpdated} updated, ${d.run.jobsClosed} no longer listed.`
              : (d.run.message ?? `Discovery ${d.run.status.toLowerCase()}.`);
          this.notifications.show(kind, text, d.run.correlationId ?? undefined, 10000);
          this.reload$.next();
        },
        error: () => this.activeRun.set(null),
      });
  }
}
