import { TestBed } from '@angular/core/testing';
import { JobMarks, MARKS_STORAGE_KEY } from './job-marks.service';

const job = { jobId: 'j1', title: 'Java Developer', company: 'Stripe' };

describe('JobMarks', () => {
  beforeEach(() => localStorage.removeItem(MARKS_STORAGE_KEY));

  it('marks, un-marks and remembers', () => {
    const marks = TestBed.inject(JobMarks);
    expect(marks.of('j1')).toBeNull();
    marks.toggle('shortlisted', job);
    expect(marks.of('j1')).toBe('shortlisted');
    expect(marks.shortlisted().map((m) => m.title)).toEqual(['Java Developer']);

    TestBed.resetTestingModule();
    const later = TestBed.inject(JobMarks);
    expect(later.of('j1')).toBe('shortlisted');
    later.toggle('shortlisted', job);
    expect(later.of('j1')).toBeNull();
  });

  it('a job is never both shortlisted and skipped', () => {
    const marks = TestBed.inject(JobMarks);
    marks.toggle('shortlisted', job);
    marks.toggle('skipped', job);
    expect(marks.of('j1')).toBe('skipped');
    expect(marks.shortlisted()).toEqual([]);
  });

  it('starts empty when the stored text is broken', () => {
    localStorage.setItem(MARKS_STORAGE_KEY, '{oops');
    expect(TestBed.inject(JobMarks).shortlisted()).toEqual([]);
  });
});
