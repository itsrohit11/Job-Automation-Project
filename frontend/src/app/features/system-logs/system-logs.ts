import { DatePipe } from '@angular/common';
import { ChangeDetectionStrategy, Component, DestroyRef, OnInit, inject, signal } from '@angular/core';
import { takeUntilDestroyed } from '@angular/core/rxjs-interop';
import { MatButtonModule } from '@angular/material/button';
import { MatPaginatorModule, PageEvent } from '@angular/material/paginator';
import { MatProgressBarModule } from '@angular/material/progress-bar';
import { MatTabsModule } from '@angular/material/tabs';
import { DiscoveryApi, SchedulerApi } from '../../core/api/discovery-api';
import { TRIGGER_LABELS, describeRejections, formatDuration } from '../../core/format';
import { DiscoveryRunDetail, DiscoveryRunSummary, PageDto, ScheduleRunView } from '../../core/models';
import { StatusChip } from '../../shared/status-chip';
import { PageIcon } from '../../shared/page-icon';

/**
 * Execution history. Phase 3 has two kinds of records: discovery runs (what was read, kept and rejected per company)
 * and scheduler runs (what was requested and when). History from later services appears here as they are built.
 */

@Component({
  selector: 'app-system-logs',
  imports: [DatePipe, MatButtonModule, MatPaginatorModule, MatProgressBarModule, MatTabsModule, StatusChip, PageIcon],
  changeDetection: ChangeDetectionStrategy.OnPush,
  templateUrl: './system-logs.html',
  styleUrl: './system-logs.scss',
})
export class SystemLogs implements OnInit {
  private readonly discovery = inject(DiscoveryApi);
  private readonly scheduler = inject(SchedulerApi);
  private readonly destroyRef = inject(DestroyRef);

  protected readonly runs = signal<PageDto<DiscoveryRunSummary> | null>(null);
  protected readonly runsPage = signal(0);
  protected readonly scheduled = signal<PageDto<ScheduleRunView> | null>(null);
  protected readonly scheduledPage = signal(0);
  protected readonly loading = signal(true);
  protected readonly failed = signal(false);
  protected readonly expanded = signal<string | null>(null);
  protected readonly detail = signal<DiscoveryRunDetail | null>(null);
  protected readonly triggerLabels = TRIGGER_LABELS;
  protected readonly duration = formatDuration;
  protected readonly rejections = describeRejections;

  ngOnInit(): void {
    this.loadRuns();
    this.loadScheduled();
  }

  protected loadRuns(): void {
    this.loading.set(true);
    this.discovery
      .runs(this.runsPage(), 10)
      .pipe(takeUntilDestroyed(this.destroyRef))
      .subscribe({
        next: (r) => {
          this.runs.set(r);
          this.loading.set(false);
          this.failed.set(false);
        },
        error: () => {
          this.loading.set(false);
          this.failed.set(true);
        },
      });
  }

  protected loadScheduled(): void {
    this.scheduler
      .history(this.scheduledPage(), 10)
      .pipe(takeUntilDestroyed(this.destroyRef))
      .subscribe({ next: (r) => this.scheduled.set(r), error: () => undefined });
  }

  protected pageRuns(e: PageEvent): void {
    this.runsPage.set(e.pageIndex);
    this.expanded.set(null);
    this.loadRuns();
  }

  protected pageScheduled(e: PageEvent): void {
    this.scheduledPage.set(e.pageIndex);
    this.loadScheduled();
  }

  protected toggle(run: DiscoveryRunSummary): void {
    if (this.expanded() === run.id) {
      this.expanded.set(null);
      return;
    }
    this.expanded.set(run.id);
    this.detail.set(null);
    this.discovery.run(run.id).pipe(takeUntilDestroyed(this.destroyRef)).subscribe({ next: (d) => this.detail.set(d), error: () => undefined });
  }
}
