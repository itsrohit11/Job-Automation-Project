import { addRules } from './watchlist';

describe('watchlist form rules', () => {
  it('needs an address, or both the source and the board name', () => {
    expect(addRules({ boardUrl: 'https://boards.greenhouse.io/stripe' })).toEqual([]);
    expect(addRules({ sourceType: 'LEVER', boardToken: 'spotify' })).toEqual([]);
    expect(addRules({ boardUrl: 'https://nvidia.wd5.myworkdayjobs.com/NVIDIAExternalCareerSite' })).toEqual([]);
    expect(addRules({ sourceType: 'WORKDAY', boardToken: 'ms:wd5:External' })).toEqual([]);
    expect(addRules({ boardUrl: null, sourceType: null, boardToken: null })[0]).toContain('job-board address');
    expect(addRules({ sourceType: 'LEVER', boardToken: null })).toHaveLength(1);
    expect(addRules({ sourceType: null, boardToken: 'spotify' })).toHaveLength(1);
  });
});
