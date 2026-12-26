import { padTime, timeProblems } from './scheduler';

describe('scheduler helpers', () => {
  it('accepts good run times', () => {
    expect(timeProblems(['09:00', '18:30'])).toEqual([]);
  });

  it('explains what is wrong with the entered times', () => {
    expect(timeProblems([])[0]).toContain('at least one');
    expect(timeProblems(['25:00'])[0]).toContain('not a time');
    expect(timeProblems(['09:00', '09:00'])[0]).toContain('more than once');
    expect(timeProblems(Array.from({ length: 13 }, (_, i) => `${String(i).padStart(2, '0')}:00`)).some((p) => p.includes('At most 12'))).toBe(true);
  });

  it('pads a hand-typed hour so it matches what the server stores', () => {
    expect(padTime('9:00')).toBe('09:00');
    expect(padTime(' 18:30 ')).toBe('18:30');
    expect(padTime('noon')).toBe('noon');
  });
});
