import { Injectable, computed, signal } from '@angular/core';

export type JobMark = 'shortlisted' | 'skipped';

export interface MarkedJob {
  readonly mark: JobMark;
  readonly jobId: string;
  readonly title: string;
  readonly company: string;
  readonly at: string;
}

export const MARKS_STORAGE_KEY = 'ja.jobMarks';

/**
 * Which jobs you shortlisted or skipped. The backend has no place for this yet, so it is kept in this browser only:
 * it does not follow you to another browser, and clearing the browser's site data clears it.
 */
@Injectable({ providedIn: 'root' })
export class JobMarks {
  private readonly marks = signal<Readonly<Record<string, MarkedJob>>>(read());

  readonly shortlisted = computed(() =>
    Object.values(this.marks())
      .filter((m) => m.mark === 'shortlisted')
      .sort((a, b) => b.at.localeCompare(a.at)),
  );

  of(jobId: string): JobMark | null {
    return this.marks()[jobId]?.mark ?? null;
  }

  /** Sets the mark, or takes it away when the job already has it. A job is never both shortlisted and skipped. */
  toggle(mark: JobMark, job: { jobId: string; title: string; company: string }): void {
    this.marks.update((all) => {
      const { [job.jobId]: previous, ...rest } = all;
      return previous?.mark === mark ? rest : { ...rest, [job.jobId]: { mark, jobId: job.jobId, title: job.title, company: job.company, at: new Date().toISOString() } };
    });
    try {
      localStorage.setItem(MARKS_STORAGE_KEY, JSON.stringify(this.marks()));
    } catch {
      // storage unavailable: the marks last until the page is closed
    }
  }
}

function read(): Record<string, MarkedJob> {
  try {
    const parsed: unknown = JSON.parse(localStorage.getItem(MARKS_STORAGE_KEY) ?? '{}');
    if (!parsed || typeof parsed !== 'object' || Array.isArray(parsed)) return {};
    return Object.fromEntries(Object.entries(parsed as Record<string, MarkedJob>).filter(([, m]) => m?.mark === 'shortlisted' || m?.mark === 'skipped'));
  } catch {
    return {};
  }
}
