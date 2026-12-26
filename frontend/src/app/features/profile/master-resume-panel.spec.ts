import { countDocument, describeCounts, isEmptyCounts, parseResumeJson } from './master-resume-panel';

describe('master resume import helpers', () => {
  it('counts items and detects an empty profile', () => {
    expect(isEmptyCounts(countDocument({ personal: { fullName: null } as never, skills: [] }))).toBe(true);
    const c = countDocument({ personal: { fullName: 'A' } as never, skills: [{} as never, {} as never], employment: [{} as never] });
    expect(c.skills).toBe(2);
    expect(c.hasPersonal).toBe(true);
    expect(isEmptyCounts(c)).toBe(false);
    expect(describeCounts(c)).toBe('0 education, 1 jobs, 0 projects, 0 certifications, 2 skills');
  });

  it('accepts a document with a personal section', () => {
    expect(parseResumeJson('{"personal":{"fullName":"A"},"skills":[]}').personal.fullName).toBe('A');
  });

  it('explains why a file was rejected', () => {
    expect(() => parseResumeJson('not json')).toThrow('not valid JSON');
    expect(() => parseResumeJson('[]')).toThrow('"personal" section');
    expect(() => parseResumeJson('{"skills":[]}')).toThrow('"personal" section');
    expect(() => parseResumeJson('{"personal":null}')).toThrow('"personal" section');
  });
});
