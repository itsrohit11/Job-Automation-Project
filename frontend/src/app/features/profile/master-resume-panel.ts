import { HttpErrorResponse } from '@angular/common/http';
import { DatePipe } from '@angular/common';
import { ChangeDetectionStrategy, Component, DestroyRef, ElementRef, inject, signal, viewChild } from '@angular/core';
import { takeUntilDestroyed } from '@angular/core/rxjs-interop';
import { FormsModule } from '@angular/forms';
import { MatButtonModule } from '@angular/material/button';
import { MatDialog } from '@angular/material/dialog';
import { MatFormFieldModule } from '@angular/material/form-field';
import { MatInputModule } from '@angular/material/input';
import { firstValueFrom } from 'rxjs';
import { MasterResumeApi } from '../../core/api/profile-api';
import { mapHttpError } from '../../core/error-mapper';
import { ImportResult, MasterResumeDocument, SnapshotSummary } from '../../core/models';
import { NotificationService } from '../../core/notification.service';
import { ConfirmDialog } from '../../shared/confirm-dialog';

export interface DocumentCounts {
  education: number;
  employment: number;
  projects: number;
  certifications: number;
  skills: number;
  hasPersonal: boolean;
}

export function countDocument(doc: Partial<MasterResumeDocument>): DocumentCounts {
  const personal = doc.personal ?? {};
  return {
    education: doc.education?.length ?? 0,
    employment: doc.employment?.length ?? 0,
    projects: doc.projects?.length ?? 0,
    certifications: doc.certifications?.length ?? 0,
    skills: doc.skills?.length ?? 0,
    hasPersonal: Object.values(personal).some((v) => v !== null && v !== undefined && v !== ''),
  };
}

export const isEmptyCounts = (c: DocumentCounts): boolean =>
  !c.hasPersonal && c.education + c.employment + c.projects + c.certifications + c.skills === 0;

export const describeCounts = (c: DocumentCounts): string =>
  `${c.education} education, ${c.employment} jobs, ${c.projects} projects, ${c.certifications} certifications, ${c.skills} skills`;

/** Reads a JSON file chosen by the user and checks that it looks like a master resume. Throws a readable Error. */
export function parseResumeJson(text: string): MasterResumeDocument {
  let data: unknown;
  try {
    data = JSON.parse(text);
  } catch {
    throw new Error('This file is not valid JSON.');
  }
  if (typeof data !== 'object' || data === null || Array.isArray(data) || typeof (data as { personal?: unknown }).personal !== 'object' || (data as { personal?: unknown }).personal === null) {
    throw new Error('This file does not look like a master resume: it has no "personal" section.');
  }
  return data as MasterResumeDocument;
}

function download(filename: string, data: unknown): void {
  const url = URL.createObjectURL(new Blob([JSON.stringify(data, null, 2)], { type: 'application/json' }));
  const a = document.createElement('a');
  a.href = url;
  a.download = filename;
  a.click();
  URL.revokeObjectURL(url);
}

@Component({
  selector: 'app-master-resume-panel',
  imports: [DatePipe, FormsModule, MatButtonModule, MatFormFieldModule, MatInputModule],
  changeDetection: ChangeDetectionStrategy.OnPush,
  template: `
    <h2>Master resume</h2>
    <p class="muted">
      Your profile is the single source of truth. A saved version is an unchangeable copy with a fingerprint, so a generated resume can always be
      traced to the exact facts it was built from.
    </p>

    @if (errors().length) {
      <div class="error-box" role="alert">
        <ul>
          @for (e of errors(); track $index) {
            <li>{{ e }}</li>
          }
        </ul>
      </div>
    }

    <div class="toolbar">
      <button mat-stroked-button type="button" (click)="exportCurrent()">Download current as JSON</button>
      <button mat-stroked-button type="button" (click)="fileInput().nativeElement.click()" [disabled]="busy()">Import from JSON…</button>
      <input #file type="file" accept=".json,application/json" hidden (change)="onFile($event)" />
    </div>

    <h3>Saved versions</h3>
    <div class="save-row">
      <mat-form-field appearance="outline" subscriptSizing="dynamic">
        <mat-label>Label (optional)</mat-label>
        <input matInput [(ngModel)]="label" maxlength="200" placeholder="e.g. After adding the Kafka project" />
      </mat-form-field>
      <button mat-flat-button type="button" (click)="saveVersion()" [disabled]="busy()">Save current profile as a new version</button>
    </div>

    @if (snapshots().length === 0) {
      <p class="muted">No versions saved yet.</p>
    } @else {
      <div class="scroll">
        <table class="plain">
          <thead>
            <tr><th>Version</th><th>Label</th><th>Saved</th><th>Fingerprint</th><th></th></tr>
          </thead>
          <tbody>
            @for (s of snapshots(); track s.id) {
              <tr>
                <td>v{{ s.versionNumber }}</td>
                <td>{{ s.label }}</td>
                <td>{{ s.createdAt | date: 'medium' }}</td>
                <td><code [title]="s.contentSha256">{{ s.contentSha256.slice(0, 12) }}</code></td>
                <td><button mat-button type="button" (click)="downloadVersion(s)">Download</button></td>
              </tr>
            }
          </tbody>
        </table>
      </div>
    }
  `,
  styles: `
    h2 { margin: 0 0 .5rem; }
    h3 { font-size: 1rem; margin: 1.5rem 0 .5rem; }
    .toolbar { display: flex; gap: .75rem; flex-wrap: wrap; }
    .save-row { display: flex; gap: .75rem; align-items: center; flex-wrap: wrap; margin-bottom: 1rem; mat-form-field { flex: 1 1 280px; } }
    .scroll { overflow-x: auto; }
    table.plain { width: 100%; border-collapse: collapse; th, td { text-align: left; padding: .4rem .6rem; border-bottom: 1px solid var(--border); } }
  `,
})
export class MasterResumePanel {
  private readonly api = inject(MasterResumeApi);
  private readonly dialog = inject(MatDialog);
  private readonly notifications = inject(NotificationService);
  private readonly destroyRef = inject(DestroyRef);

  protected readonly fileInput = viewChild.required<ElementRef<HTMLInputElement>>('file');
  protected readonly snapshots = signal<readonly SnapshotSummary[]>([]);
  protected readonly errors = signal<readonly string[]>([]);
  protected readonly busy = signal(false);
  protected label = '';

  constructor() {
    this.loadSnapshots();
  }

  private loadSnapshots(): void {
    this.api.snapshots().pipe(takeUntilDestroyed(this.destroyRef)).subscribe((list) => this.snapshots.set(list));
  }

  protected exportCurrent(): void {
    this.api.current().subscribe((doc) => download(`master-resume-${new Date().toISOString().slice(0, 10)}.json`, doc));
  }

  protected downloadVersion(s: SnapshotSummary): void {
    this.api.snapshot(s.id).subscribe((detail) => download(`master-resume-v${s.versionNumber}.json`, detail.document));
  }

  protected saveVersion(): void {
    this.busy.set(true);
    this.errors.set([]);
    this.api.createSnapshot(this.label.trim() || null).subscribe({
      next: (s) => {
        this.busy.set(false);
        this.label = '';
        this.notifications.show('success', `Saved version v${s.versionNumber}.`, undefined, 4000);
        this.loadSnapshots();
      },
      error: () => this.busy.set(false),
    });
  }

  protected async onFile(event: Event): Promise<void> {
    const input = event.target as HTMLInputElement;
    const file = input.files?.[0];
    input.value = ''; // allows choosing the same file again
    if (!file) return;
    this.errors.set([]);
    let doc: MasterResumeDocument;
    try {
      doc = parseResumeJson(await file.text());
    } catch (e) {
      this.errors.set([(e as Error).message]);
      return;
    }
    await this.confirmAndImport(doc);
  }

  private async confirmAndImport(doc: MasterResumeDocument): Promise<void> {
    this.busy.set(true);
    try {
      const current = countDocument(await firstValueFrom(this.api.current()));
      const incoming = countDocument(doc);
      const confirmed = await firstValueFrom(
        this.dialog
          .open(ConfirmDialog, {
            data: {
              title: 'Replace your profile with this file?',
              message:
                `The file contains: ${describeCounts(incoming)}.\n` +
                (isEmptyCounts(current)
                  ? 'Your profile is empty, so nothing is lost.'
                  : `Your current profile (${describeCounts(current)}) will be replaced.\nA version "Before import" is saved first so you can get it back.`),
              confirmLabel: 'Import',
              destructive: !isEmptyCounts(current),
            },
          })
          .afterClosed(),
      );
      if (!confirmed) return;
      if (!isEmptyCounts(current)) {
        await firstValueFrom(this.api.createSnapshot('Before import'));
      }
      const result: ImportResult = await firstValueFrom(this.api.importDocument(doc));
      this.notifications.show('success', `Imported: ${result.education} education, ${result.employment} jobs, ${result.projects} projects, ${result.certifications} certifications, ${result.skills} skills.`, undefined, 8000);
      this.loadSnapshots();
    } catch (e) {
      if (e instanceof HttpErrorResponse) {
        const ui = mapHttpError(e);
        if (ui.status === 400 || ui.status === 409) {
          this.errors.set(ui.details.length ? ['The file was not imported. Nothing was changed.', ...ui.details] : [ui.message]);
        }
      }
    } finally {
      this.busy.set(false);
    }
  }
}
