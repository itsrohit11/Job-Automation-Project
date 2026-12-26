import { addUnique } from './chip-list-field';

describe('addUnique', () => {
  it('adds a trimmed value', () => {
    expect(addUnique(['Java'], '  Spring  ', 10)).toEqual(['Java', 'Spring']);
  });
  it('ignores blanks and duplicates regardless of case', () => {
    const list = ['Java'];
    expect(addUnique(list, '   ', 10)).toBe(list);
    expect(addUnique(list, 'java', 10)).toBe(list);
  });
  it('stops at the maximum', () => {
    const list = ['a', 'b'];
    expect(addUnique(list, 'c', 2)).toBe(list);
  });
});
