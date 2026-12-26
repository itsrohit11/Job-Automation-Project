import { AnalysisSummary, JobSummary } from '../../core/models';
import { filterRows, shortlistRow, toRow } from './recommendations-model';

const now = Date.parse('2026-12-23T12:00:00Z');
const analysis = (over: Partial<AnalysisSummary>): AnalysisSummary => ({
  id: 'a1', jobId: 'j1', jobTitle: 'Java Developer', companyName: 'Stripe', status: 'DONE', score: 91, recommendation: 'STRONG_MATCH',
  attempts: 1, errorCode: null, errorMessage: null, createdAt: '2026-12-23T10:00:00Z', completedAt: '2026-12-23T10:01:00Z', ...over,
});
const job = (over: Partial<JobSummary>): JobSummary => ({
  id: 'j1', companyName: 'Stripe', title: 'Java Developer', location: 'Pune, India', workMode: 'HYBRID', department: null, employmentType: null,
  applyUrl: 'https://example.com', postedAt: null, firstSeenAt: '2026-12-20T10:00:00Z', lastSeenAt: '2026-12-23T10:00:00Z', status: 'ACTIVE',
  matchedRole: null, matchedSkills: [], ...over,
});
const all = { text: '', remote: false, recent: false };

describe('recommendation rows', () => {
  it('adds place and work mode from the job, and does without them when the job is not known', () => {
    expect(toRow(analysis({}), job({})).place).toBe('Pune, India · Hybrid');
    expect(toRow(analysis({}), job({ workMode: 'UNKNOWN', location: null })).place).toBe('');
    expect(toRow(analysis({}), undefined).place).toBe('');
  });

  it('says why there is no score', () => {
    expect(toRow(analysis({ status: 'PENDING', score: null }), undefined).note).toBe('Waiting to be analysed');
    expect(toRow(analysis({ status: 'FAILED', score: null, errorMessage: 'refused' }), undefined).note).toBe('Failed: refused');
  });

  it('searches title, company and place, ignoring case', () => {
    const rows = [toRow(analysis({}), job({})), toRow(analysis({ jobId: 'j2', jobTitle: 'Tester', companyName: 'Figma' }), undefined)];
    expect(filterRows(rows, { ...all, text: ' pune ' }, now).map((r) => r.jobId)).toEqual(['j1']);
    expect(filterRows(rows, { ...all, text: 'FIGMA' }, now).map((r) => r.jobId)).toEqual(['j2']);
    expect(filterRows(rows, all, now)).toHaveLength(2);
  });

  it('filters by work mode and by the last 24 hours (when the job was found, not when it was analysed)', () => {
    const rows = [
      toRow(analysis({ jobId: 'old-hybrid' }), job({})),
      toRow(analysis({ jobId: 'new-onsite' }), job({ workMode: 'ONSITE', firstSeenAt: '2026-12-23T09:00:00Z' })),
      toRow(analysis({ jobId: 'unknown' }), undefined),
    ];
    expect(filterRows(rows, { ...all, remote: true }, now).map((r) => r.jobId)).toEqual(['old-hybrid']);
    expect(filterRows(rows, { ...all, recent: true }, now).map((r) => r.jobId)).toEqual(['new-onsite', 'unknown']);
  });

  it('a shortlisted job uses the loaded analysis when there is one', () => {
    const mark = { mark: 'shortlisted' as const, jobId: 'j1', title: 'Java Developer', company: 'Stripe', at: '2026-12-23T10:00:00Z' };
    const row = toRow(analysis({}), job({}));
    expect(shortlistRow(mark, new Map([['j1', row]]), undefined).score).toBe(91);
    expect(shortlistRow(mark, new Map(), undefined)).toMatchObject({ score: null, title: 'Java Developer', company: 'Stripe' });
  });
});
