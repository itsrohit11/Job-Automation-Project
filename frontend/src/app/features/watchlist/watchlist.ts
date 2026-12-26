import { DatePipe } from '@angular/common';
import { ChangeDetectionStrategy, Component, DestroyRef, OnInit, inject, signal } from '@angular/core';
import { takeUntilDestroyed } from '@angular/core/rxjs-interop';
import { FormsModule } from '@angular/forms';
import { MatButtonModule } from '@angular/material/button';
import { MatCheckboxModule } from '@angular/material/checkbox';
import { MAT_DIALOG_DATA, MatDialog, MatDialogModule } from '@angular/material/dialog';
import { MatProgressBarModule } from '@angular/material/progress-bar';
import { MatSlideToggleModule } from '@angular/material/slide-toggle';
import { MatTableModule } from '@angular/material/table';
import { RouterLink } from '@angular/router';
import { DiscoveryApi } from '../../core/api/discovery-api';
import { NotificationService } from '../../core/notification.service';
import { WatchlistEntry, WatchlistCreate } from '../../core/models';
import { FieldConfig } from '../../shared/field-config';
import { RecordDialog, RecordDialogData } from '../../shared/record-dialog';
import { StatusChip } from '../../shared/status-chip';
import { CompanyBadge } from '../../shared/company-badge';
import { PageIcon } from '../../shared/page-icon';
import { Icon } from '../../shared/icon';

type Row = Record<string, unknown>;

export const ADD_FIELDS: readonly FieldConfig[] = [
  {
    kind: 'url',
    key: 'boardUrl',
    label: 'Job-board address',
    full: true,
    maxLength: 300,
    hint: 'Paste the careers page of the company, e.g. https://boards.greenhouse.io/stripe, https://jobs.lever.co/spotify or https://nvidia.wd5.myworkdayjobs.com/NVIDIAExternalCareerSite',
  },
  {
    kind: 'select',
    key: 'sourceType',
    label: 'Or choose the source…',
    options: [
      { value: '', label: '— use the address above —' },
      { value: 'GREENHOUSE', label: 'Greenhouse' },
      { value: 'LEVER', label: 'Lever' },
      { value: 'LEVER_EU', label: 'Lever (EU)' },
      { value: 'WORKDAY', label: 'Workday (name: tenant:pod:site)' },
    ],
  },
  { kind: 'text', key: 'boardToken', label: '…and the board name', maxLength: 100, hint: 'The last part of the board address. Workday: tenant:pod:site, e.g. nvidia:wd5:NVIDIAExternalCareerSite' },
  { kind: 'text', key: 'name', label: 'Name to show', maxLength: 200, full: true, hint: 'Optional. Defaults to the board name' },
  { kind: 'textarea', key: 'notes', label: 'Notes', maxLength: 500, rows: 2 },
];

export const EDIT_FIELDS: readonly FieldConfig[] = [
  { kind: 'text', key: 'name', label: 'Name to show', required: true, maxLength: 200, full: true },
  { kind: 'textarea', key: 'notes', label: 'Notes', maxLength: 500, rows: 2 },
  { kind: 'checkbox', key: 'enabled', label: 'Check this company in every run' },
];

/** Either an address, or both the source and the board name. */
export function addRules(payload: Row): string[] {
  const hasUrl = typeof payload['boardUrl'] === 'string' && payload['boardUrl'] !== '';
  const hasPair = !!payload['sourceType'] && !!payload['boardToken'];
  return hasUrl || hasPair ? [] : ['Paste the job-board address, or choose the source and enter the board name.'];
}


@Component({
  selector: 'app-delete-company-dialog',
  imports: [MatDialogModule, MatButtonModule, MatCheckboxModule, FormsModule],
  changeDetection: ChangeDetectionStrategy.OnPush,
  template: `
    <h2 mat-dialog-title>Remove {{ data.name }}?</h2>
    <mat-dialog-content>
      <p>It will no longer be checked. Jobs already found stay in your list unless you tick the box below.</p>
      <mat-checkbox [(ngModel)]="deleteJobs">Also delete the jobs found from this company</mat-checkbox>
    </mat-dialog-content>
    <mat-dialog-actions align="end">
      <button mat-button type="button" [mat-dialog-close]="null" cdkFocusInitial>Cancel</button>
      <button mat-flat-button type="button" [mat-dialog-close]="{ deleteJobs }">Remove</button>
    </mat-dialog-actions>
  `,
})
export class DeleteCompanyDialog {
  protected readonly data = inject<{ name: string; jobCount: number | null }>(MAT_DIALOG_DATA);
  protected deleteJobs = false;
}

@Component({
  selector: 'app-watchlist',
  imports: [DatePipe, MatButtonModule, MatProgressBarModule, MatSlideToggleModule, MatTableModule, RouterLink, StatusChip, CompanyBadge, PageIcon, Icon],
  changeDetection: ChangeDetectionStrategy.OnPush,
  templateUrl: './watchlist.html',
  styleUrl: './watchlist.scss',
})
export class Watchlist implements OnInit {
  private readonly api = inject(DiscoveryApi);
  private readonly dialog = inject(MatDialog);
  private readonly notifications = inject(NotificationService);
  private readonly destroyRef = inject(DestroyRef);

  protected readonly rows = signal<readonly WatchlistEntry[]>([]);
  protected readonly loading = signal(true);
  protected readonly loadFailed = signal(false);
  protected readonly columns = ['company', 'source', 'enabled', 'checked', 'actions'];

  ngOnInit(): void {
    this.reload();
  }

  protected reload(): void {
    this.loading.set(true);
    this.loadFailed.set(false);
    this.api
      .watchlist()
      .pipe(takeUntilDestroyed(this.destroyRef))
      .subscribe({
        next: (list) => {
          this.rows.set(list);
          this.loading.set(false);
        },
        error: () => {
          this.loading.set(false);
          this.loadFailed.set(true);
        },
      });
  }

  protected add(): void {
    this.open({
      title: 'Add a company',
      fields: ADD_FIELDS,
      value: null,
      validate: addRules,
      save: (p) => this.api.addCompany(p as unknown as WatchlistCreate),
    }, 'Company added.');
  }

  protected edit(c: WatchlistEntry): void {
    this.open({
      title: `Edit ${c.name}`,
      fields: EDIT_FIELDS,
      value: { name: c.name, notes: c.notes, enabled: c.enabled },
      save: (p) => this.api.updateCompany(c.id, { name: p['name'] as string, enabled: p['enabled'] === true, notes: (p['notes'] as string | null) ?? null }),
    }, 'Saved.');
  }

  protected toggle(c: WatchlistEntry, enabled: boolean): void {
    this.api.updateCompany(c.id, { name: c.name, enabled, notes: c.notes }).subscribe({
      next: (updated) => this.rows.update((list) => list.map((x) => (x.id === c.id ? updated : x))),
      error: () => this.reload(),
    });
  }

  protected remove(c: WatchlistEntry): void {
    this.dialog
      .open(DeleteCompanyDialog, { data: { name: c.name, jobCount: null } })
      .afterClosed()
      .subscribe((result: { deleteJobs: boolean } | null) => {
        if (!result) return;
        this.api.deleteCompany(c.id, result.deleteJobs).subscribe(() => {
          this.notifications.show('success', `${c.name} removed${result.deleteJobs ? ' together with its jobs' : ''}.`, undefined, 5000);
          this.reload();
        });
      });
  }

  private open(data: RecordDialogData, doneMessage: string): void {
    this.dialog
      .open(RecordDialog, { data, maxWidth: '95vw', autoFocus: 'first-tabbable' })
      .afterClosed()
      .subscribe((result) => {
        if (!result) return;
        this.notifications.show('success', doneMessage, undefined, 4000);
        this.reload();
      });
  }
}
