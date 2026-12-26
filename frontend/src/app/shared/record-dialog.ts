import { ChangeDetectionStrategy, Component, inject, signal } from '@angular/core';
import { MAT_DIALOG_DATA, MatDialogModule, MatDialogRef } from '@angular/material/dialog';
import { Observable } from 'rxjs';
import { mapHttpError } from '../core/error-mapper';
import { HttpErrorResponse } from '@angular/common/http';
import { FieldConfig } from './field-config';
import { RecordForm } from './record-form.component';

type Row = Record<string, unknown>;

export interface RecordDialogData {
  title: string;
  fields: readonly FieldConfig[];
  /** Record being edited, or null to create. */
  value: Row | null;
  /** Merged into the payload unchanged (the id when editing). */
  extra?: Row;
  validate?: (payload: Row) => string[];
  /** Sends the record to the server; the dialog stays open and shows the problem if this fails. */
  save: (payload: Row) => Observable<unknown>;
}

@Component({
  selector: 'app-record-dialog',
  imports: [MatDialogModule, RecordForm],
  changeDetection: ChangeDetectionStrategy.OnPush,
  template: `
    <h2 mat-dialog-title>{{ data.title }}</h2>
    <mat-dialog-content>
      <app-record-form
        [fields]="data.fields"
        [value]="data.value"
        [extra]="data.extra ?? {}"
        [validate]="data.validate ?? noRules"
        [saving]="saving()"
        [serverErrors]="serverErrors()"
        [showCancel]="true"
        (saved)="save($event)"
        (cancelled)="ref.close()"
      />
    </mat-dialog-content>
  `,
  styles: `
    mat-dialog-content { min-width: min(720px, 86vw); padding-top: .5rem !important; }
    app-record-form { --form-actions-position: sticky; --form-actions-bg: var(--mat-dialog-container-color, #fff); }
  `,
})
export class RecordDialog {
  protected readonly data = inject<RecordDialogData>(MAT_DIALOG_DATA);
  protected readonly ref = inject<MatDialogRef<RecordDialog, unknown>>(MatDialogRef);
  protected readonly saving = signal(false);
  protected readonly serverErrors = signal<readonly string[]>([]);
  protected readonly noRules = () => [];

  protected save(payload: Row): void {
    this.saving.set(true);
    this.serverErrors.set([]);
    this.data.save(payload).subscribe({
      next: (saved) => this.ref.close(saved ?? true),
      error: (e: unknown) => {
        this.saving.set(false);
        const ui = e instanceof HttpErrorResponse ? mapHttpError(e) : null;
        this.serverErrors.set(ui ? (ui.details.length ? ui.details : [ui.message]) : ['The item could not be saved.']);
      },
    });
  }
}
