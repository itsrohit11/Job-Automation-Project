import { DatePipe } from '@angular/common';
import { HttpErrorResponse } from '@angular/common/http';
import { ChangeDetectionStrategy, Component, DestroyRef, OnInit, computed, inject, signal } from '@angular/core';
import { takeUntilDestroyed } from '@angular/core/rxjs-interop';
import { FormControl, FormGroup, FormsModule, ReactiveFormsModule, Validators } from '@angular/forms';
import { MatButtonModule } from '@angular/material/button';
import { MatFormFieldModule } from '@angular/material/form-field';
import { MatInputModule } from '@angular/material/input';
import { MatPaginatorModule, PageEvent } from '@angular/material/paginator';
import { MatProgressBarModule } from '@angular/material/progress-bar';
import { MatSlideToggleModule } from '@angular/material/slide-toggle';
import { MatTableModule } from '@angular/material/table';
import { interval } from 'rxjs';
import { SchedulerApi } from '../../core/api/discovery-api';
import { mapHttpError } from '../../core/error-mapper';
import { TRIGGER_LABELS, formatInZone, isValidTime, timeZoneNames } from '../../core/format';
import { PageDto, ScheduleRunView, ScheduleView } from '../../core/models';
import { NotificationService } from '../../core/notification.service';
import { ChipListField } from '../../shared/chip-list-field';
import { StatusChip } from '../../shared/status-chip';
import { PageIcon } from '../../shared/page-icon';

/** Problems with the entered run times, in words; empty when they are fine. */
export function timeProblems(times: readonly string[]): string[] {
  const problems: string[] = [];
  if (times.length === 0) problems.push('Enter at least one run time, for example 09:00.');
  if (times.length > 12) problems.push('At most 12 run times.');
  const seen = new Set<string>();
  for (const t of times) {
    if (!isValidTime(t)) problems.push(`"${t}" is not a time like 09:00 (24-hour).`);
    else if (seen.has(t.trim())) problems.push(`${t.trim()} is entered more than once.`);
    else seen.add(t.trim());
  }
  return problems;
}

/** "9:00" typed by hand becomes "09:00" so the chip matches what the server stores. */
export function padTime(value: string): string {
  const m = /^(\d{1,2}):(\d{2})$/.exec(value.trim());
  return m ? `${m[1].padStart(2, '0')}:${m[2]}` : value.trim();
}


@Component({
  selector: 'app-scheduler',
  imports: [
    DatePipe,
    FormsModule,
    ReactiveFormsModule,
    MatButtonModule,
    MatFormFieldModule,
    MatInputModule,
    MatPaginatorModule,
    MatProgressBarModule,
    MatSlideToggleModule,
    MatTableModule,
    ChipListField,
    StatusChip, PageIcon],
  changeDetection: ChangeDetectionStrategy.OnPush,
  templateUrl: './scheduler.html',
  styleUrl: './scheduler.scss',
})
export class Scheduler implements OnInit {
  private readonly api = inject(SchedulerApi);
  private readonly notifications = inject(NotificationService);
  private readonly destroyRef = inject(DestroyRef);

  protected readonly schedule = signal<ScheduleView | null>(null);
  protected readonly times = signal<readonly string[]>([]);
  protected readonly errors = signal<readonly string[]>([]);
  protected readonly loading = signal(true);
  protected readonly loadFailed = signal(false);
  protected readonly saving = signal(false);
  protected readonly zones = timeZoneNames();
  protected readonly form = new FormGroup({
    enabled: new FormControl(true, { nonNullable: true }),
    timezone: new FormControl('Asia/Kolkata', { nonNullable: true, validators: [Validators.required] }),
    catchUpHours: new FormControl(12, { nonNullable: true, validators: [Validators.required, Validators.min(0), Validators.max(48)] }),
  });
  private readonly dirtyTimes = signal(false);

  protected readonly history = signal<PageDto<ScheduleRunView> | null>(null);
  protected readonly historyPage = signal(0);
  protected readonly historySize = signal(10);
  protected readonly columns = ['when', 'slot', 'trigger', 'status', 'result'];
  protected readonly triggerLabels = TRIGGER_LABELS;
  protected readonly waiting = computed(() => this.history()?.items.some((r) => r.status === 'REQUESTED') ?? false);
  protected readonly nextRun = computed(() => {
    const s = this.schedule();
    return s?.enabled && s.nextRunAt ? formatInZone(s.nextRunAt, s.timezone) : '';
  });

  ngOnInit(): void {
    this.api
      .schedules()
      .pipe(takeUntilDestroyed(this.destroyRef))
      .subscribe({
        next: (list) => {
          this.loading.set(false);
          if (list.length > 0) this.apply(list[0]);
        },
        error: () => {
          this.loading.set(false);
          this.loadFailed.set(true);
        },
      });
    this.loadHistory();
    // While a run is waiting for its answer, look again every few seconds.
    interval(4000)
      .pipe(takeUntilDestroyed(this.destroyRef))
      .subscribe(() => {
        if (this.waiting()) this.loadHistory();
      });
  }

  private apply(s: ScheduleView): void {
    this.schedule.set(s);
    this.times.set(s.runTimes);
    this.form.reset({ enabled: s.enabled, timezone: s.timezone, catchUpHours: s.catchUpHours }, { emitEvent: false });
    this.dirtyTimes.set(false);
  }

  protected setTimes(values: readonly string[]): void {
    this.times.set(values.map(padTime));
    this.dirtyTimes.set(true);
  }

  protected get changed(): boolean {
    return this.form.dirty || this.dirtyTimes();
  }

  protected loadHistory(): void {
    this.api
      .history(this.historyPage(), this.historySize())
      .pipe(takeUntilDestroyed(this.destroyRef))
      .subscribe({ next: (h) => this.history.set(h), error: () => undefined });
  }

  protected changeHistoryPage(e: PageEvent): void {
    this.historyPage.set(e.pageIndex);
    this.historySize.set(e.pageSize);
    this.loadHistory();
  }

  protected save(): void {
    const s = this.schedule();
    if (!s) return;
    const problems = timeProblems(this.times());
    if (this.form.invalid) problems.push('Check the time zone and the catch-up hours (0 to 48).');
    this.errors.set(problems);
    if (problems.length > 0) return;
    const v = this.form.getRawValue();
    this.saving.set(true);
    this.api.update(s.id, { runTimes: [...this.times()], timezone: v.timezone.trim(), enabled: v.enabled, catchUpHours: v.catchUpHours }).subscribe({
      next: (updated) => {
        this.saving.set(false);
        this.apply(updated);
        this.notifications.show('success', 'Schedule saved.', undefined, 4000);
      },
      error: (e: unknown) => {
        this.saving.set(false);
        const ui = e instanceof HttpErrorResponse ? mapHttpError(e) : null;
        if (ui && (ui.status === 400 || ui.status === 409)) this.errors.set(ui.details.length ? ui.details : [ui.message]);
      },
    });
  }

  protected runNow(): void {
    const s = this.schedule();
    if (!s) return;
    this.api.runNow(s.id).subscribe({
      next: () => {
        this.notifications.show('info', 'Discovery requested. The result appears in the history below.', undefined, 5000);
        this.historyPage.set(0);
        this.loadHistory();
      },
      error: (e: unknown) => {
        if (e instanceof HttpErrorResponse) this.notifications.show('warning', mapHttpError(e).message);
      },
    });
  }

  protected resultText(r: ScheduleRunView): string {
    if (r.status === 'REQUESTED') return 'Waiting for job discovery…';
    if (r.jobsNew !== null) return `${r.jobsNew} new job${r.jobsNew === 1 ? '' : 's'} (${r.jobsMatched ?? 0} matching of ${r.jobsFetched ?? 0} read)${r.message ? ' · ' + r.message : ''}`;
    return r.message ?? '';
  }
}
