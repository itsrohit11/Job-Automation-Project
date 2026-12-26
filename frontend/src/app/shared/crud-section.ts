import { ChangeDetectionStrategy, Component, DestroyRef, inject, input, signal, OnInit, computed } from '@angular/core';
import { takeUntilDestroyed } from '@angular/core/rxjs-interop';
import { MatButtonModule } from '@angular/material/button';
import { MatDialog } from '@angular/material/dialog';
import { MatProgressBarModule } from '@angular/material/progress-bar';
import { MatTableModule } from '@angular/material/table';
import { SectionApi } from '../core/api/section-api';
import { NotificationService } from '../core/notification.service';
import { ConfirmDialog } from './confirm-dialog';
import { FieldConfig } from './field-config';
import { RecordDialog, RecordDialogData } from './record-dialog';

type Row = Record<string, unknown>;

export interface CrudConfig<T extends { id?: string }> {
  /** Singular noun for buttons and messages, e.g. "education". */
  noun: string;
  heading: string;
  emptyText: string;
  api: SectionApi<T>;
  fields: readonly FieldConfig[];
  columns: readonly { header: string; value: (row: T) => string }[];
  /** Short name of a row for the delete confirmation. */
  describe: (row: T) => string;
  validate?: (payload: Row) => string[];
  /** Values for a new record before the user types anything. */
  defaults?: Row;
}

/** A table plus add / edit / delete dialogs for one profile section. */
@Component({
  selector: 'app-crud-section',
  imports: [MatTableModule, MatButtonModule, MatProgressBarModule],
  changeDetection: ChangeDetectionStrategy.OnPush,
  template: `
    <div class="head">
      <h2>{{ config().heading }}</h2>
      <button mat-flat-button type="button" (click)="add()">Add {{ config().noun }}</button>
    </div>
    @if (loading()) {
      <mat-progress-bar mode="indeterminate" />
    }
    @if (loadFailed()) {
      <p class="error-box" role="alert">Could not load this list. <button mat-button type="button" (click)="reload()">Try again</button></p>
    } @else if (!loading() && rows().length === 0) {
      <p class="muted">{{ config().emptyText }}</p>
    } @else {
      <div class="scroll">
        <table mat-table [dataSource]="rows()">
          @for (c of config().columns; track c.header; let i = $index) {
            <ng-container [matColumnDef]="'c' + i">
              <th mat-header-cell *matHeaderCellDef>{{ c.header }}</th>
              <td mat-cell *matCellDef="let row">{{ c.value(row) }}</td>
            </ng-container>
          }
          <ng-container matColumnDef="actions">
            <th mat-header-cell *matHeaderCellDef class="actions-col"><span class="visually-hidden">Actions</span></th>
            <td mat-cell *matCellDef="let row" class="actions-col">
              <button mat-button type="button" (click)="edit(row)">Edit</button>
              <button mat-button type="button" (click)="remove(row)">Delete</button>
            </td>
          </ng-container>
          <tr mat-header-row *matHeaderRowDef="displayedColumns()"></tr>
          <tr mat-row *matRowDef="let row; columns: displayedColumns()"></tr>
        </table>
      </div>
    }
  `,
  styles: `
    .head { display: flex; justify-content: space-between; align-items: center; margin-bottom: .5rem; }
    h2 { margin: 0; }
    .scroll { overflow-x: auto; }
    table { width: 100%; }
    .actions-col { width: 1%; white-space: nowrap; text-align: right; }
    .visually-hidden { position: absolute; width: 1px; height: 1px; overflow: hidden; clip: rect(0 0 0 0); }
  `,
})
export class CrudSection<T extends { id?: string }> implements OnInit {
  readonly config = input.required<CrudConfig<T>>();

  private readonly dialog = inject(MatDialog);
  private readonly notifications = inject(NotificationService);
  private readonly destroyRef = inject(DestroyRef);

  protected readonly rows = signal<readonly T[]>([]);
  protected readonly loading = signal(true);
  protected readonly loadFailed = signal(false);
  protected readonly displayedColumns = computed(() => [...this.config().columns.map((_, i) => 'c' + i), 'actions']);

  ngOnInit(): void {
    this.reload();
  }

  protected reload(): void {
    this.loading.set(true);
    this.loadFailed.set(false);
    this.config()
      .api.list()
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
    const c = this.config();
    this.open({
      title: `Add ${c.noun}`,
      fields: c.fields,
      value: c.defaults ?? null,
      validate: c.validate,
      save: (payload) => c.api.create(payload as unknown as T),
    });
  }

  protected edit(row: T): void {
    const c = this.config();
    this.open({
      title: `Edit ${c.noun}`,
      fields: c.fields,
      value: row as unknown as Row,
      extra: { id: row.id },
      validate: c.validate,
      save: (payload) => c.api.update(row.id as string, payload as unknown as T),
    });
  }

  protected remove(row: T): void {
    const c = this.config();
    this.dialog
      .open(ConfirmDialog, {
        data: { title: `Delete ${c.noun}?`, message: `"${c.describe(row)}" will be removed from your profile.\nResumes you already saved keep their own copy.`, confirmLabel: 'Delete', destructive: true },
      })
      .afterClosed()
      .subscribe((yes) => {
        if (!yes) return;
        c.api.remove(row.id as string).subscribe(() => {
          this.notifications.show('success', `Deleted ${c.noun}.`, undefined, 4000);
          this.reload();
        });
      });
  }

  private open(data: RecordDialogData): void {
    this.dialog
      .open(RecordDialog, { data, maxWidth: '95vw', autoFocus: 'first-tabbable' })
      .afterClosed()
      .subscribe((result) => {
        if (!result) return;
        this.notifications.show('success', `Saved ${this.config().noun}.`, undefined, 4000);
        this.reload();
      });
  }
}
