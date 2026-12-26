import { Preferences, RolePreference } from '../../core/models';

export interface RoleGroup {
  category: string;
  roles: readonly RolePreference[];
  enabledCount: number;
}

export type ListKey =
  | 'locations'
  | 'requiredSkills'
  | 'optionalSkills'
  | 'companySizes'
  | 'companyTypes'
  | 'industries'
  | 'employmentTypes'
  | 'excludedCompanies'
  | 'excludedTitles'
  | 'excludedKeywords';

export interface ListDefinition {
  key: ListKey;
  label: string;
  hint: string;
}

export const WANTED_LISTS: readonly ListDefinition[] = [
  { key: 'locations', label: 'Locations', hint: 'Cities or countries, e.g. Mumbai, Pune, Remote India' },
  { key: 'requiredSkills', label: 'Skills a job should ask for', hint: 'A job is kept only if it mentions at least one, e.g. Java, Spring Boot' },
  { key: 'optionalSkills', label: 'Nice-to-have skills', hint: 'Jobs that mention these rank higher' },
  { key: 'employmentTypes', label: 'Employment types', hint: 'e.g. Full-time, Contract' },
  { key: 'companySizes', label: 'Company sizes', hint: 'e.g. 51-200, 201-500, 1000+' },
  { key: 'companyTypes', label: 'Company types', hint: 'e.g. Product, Startup, Enterprise' },
  { key: 'industries', label: 'Industries', hint: 'e.g. Aviation, Fintech' },
];

export const EXCLUDED_LISTS: readonly ListDefinition[] = [
  { key: 'excludedCompanies', label: 'Companies to skip', hint: 'Their jobs are never shown' },
  { key: 'excludedTitles', label: 'Job titles to skip', hint: 'e.g. Intern, Trainee' },
  { key: 'excludedKeywords', label: 'Words that rule a job out', hint: 'e.g. unpaid, commission only' },
];

/** Groups roles by category, keeping the order in which categories first appear. */
export function groupRoles(roles: readonly RolePreference[]): RoleGroup[] {
  const groups = new Map<string, RolePreference[]>();
  for (const r of roles) {
    const list = groups.get(r.category) ?? [];
    list.push(r);
    groups.set(r.category, list);
  }
  return [...groups].map(([category, list]) => ({ category, roles: list, enabledCount: list.filter((r) => r.enabled).length }));
}

export function setCategoryEnabled(roles: readonly RolePreference[], category: string, enabled: boolean): RolePreference[] {
  return roles.map((r) => (r.category === category ? { ...r, enabled } : r));
}

/** Adds an enabled role unless that title already exists in any category (ignoring case): the server keeps titles unique. */
export function addRole(roles: readonly RolePreference[], category: string, title: string): RolePreference[] {
  const c = category.trim();
  const t = title.trim();
  if (!c || !t) return [...roles];
  if (roles.some((r) => r.title.toLowerCase() === t.toLowerCase())) return [...roles];
  const existing = roles.find((r) => r.category.toLowerCase() === c.toLowerCase());
  return [...roles, { category: existing?.category ?? c, title: t, enabled: true }];
}

/** Problems the server would also report, found before sending. */
export function validatePreferences(p: Pick<Preferences, 'minSalary' | 'maxSalary' | 'minExperienceYears' | 'maxExperienceYears' | 'salaryCurrency' | 'postedWithinDays'>): string[] {
  const problems: string[] = [];
  if (p.minSalary !== null && p.maxSalary !== null && p.minSalary > p.maxSalary) problems.push('Minimum salary must not be higher than maximum salary.');
  if (p.minExperienceYears !== null && p.maxExperienceYears !== null && p.minExperienceYears > p.maxExperienceYears) problems.push('Minimum experience must not be higher than maximum experience.');
  if (p.salaryCurrency !== null && !/^[A-Za-z]{3}$/.test(p.salaryCurrency)) problems.push('Currency must be a 3-letter code such as INR.');
  if (p.postedWithinDays !== null && (p.postedWithinDays < 1 || p.postedWithinDays > 90)) problems.push('"Posted within" must be between 1 and 90 days.');
  return problems;
}
