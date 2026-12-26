import { RolePreference } from '../../core/models';
import { addRole, groupRoles, setCategoryEnabled, validatePreferences } from './preferences-model';

const roles: RolePreference[] = [
  { category: 'Backend', title: 'Java Developer', enabled: true },
  { category: 'AI', title: 'LLM Engineer', enabled: false },
  { category: 'Backend', title: 'Spring Boot Developer', enabled: false },
];

describe('preferences model', () => {
  it('groups roles by category in first-seen order and counts the enabled ones', () => {
    const g = groupRoles(roles);
    expect(g.map((x) => x.category)).toEqual(['Backend', 'AI']);
    expect(g[0].roles.length).toBe(2);
    expect(g[0].enabledCount).toBe(1);
    expect(g[1].enabledCount).toBe(0);
  });

  it('enables or disables a whole category without touching others', () => {
    const out = setCategoryEnabled(roles, 'Backend', true);
    expect(out.filter((r) => r.enabled).map((r) => r.title)).toEqual(['Java Developer', 'Spring Boot Developer']);
    expect(out[1].enabled).toBe(false);
    expect(roles[2].enabled).toBe(false); // input not mutated
  });

  it('adds an enabled role, reusing the spelling of an existing category, and ignores duplicate titles', () => {
    const added = addRole(roles, 'backend', ' Kotlin Developer ');
    expect(added.at(-1)).toEqual({ category: 'Backend', title: 'Kotlin Developer', enabled: true });
    expect(addRole(roles, 'BACKEND', 'java developer').length).toBe(roles.length);
    expect(addRole(roles, 'Somewhere else', 'Java Developer').length).toBe(roles.length); // titles are unique across categories
    expect(addRole(roles, ' ', 'x').length).toBe(roles.length);
    expect(addRole(roles, 'New', '').length).toBe(roles.length);
  });

  it('finds range problems before saving', () => {
    const ok = { minSalary: 1, maxSalary: 2, minExperienceYears: 0, maxExperienceYears: 5, salaryCurrency: 'INR', postedWithinDays: 7 };
    expect(validatePreferences(ok)).toEqual([]);
    expect(validatePreferences({ ...ok, minSalary: 3 })[0]).toContain('salary');
    expect(validatePreferences({ ...ok, minExperienceYears: 9 })[0]).toContain('experience');
    expect(validatePreferences({ ...ok, salaryCurrency: 'RS' })[0]).toContain('3-letter');
    expect(validatePreferences({ ...ok, postedWithinDays: 120 })[0]).toContain('1 and 90');
  });
});
