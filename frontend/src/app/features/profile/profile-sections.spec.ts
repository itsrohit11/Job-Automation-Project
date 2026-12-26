import { dateOrderProblem, employmentRules } from './profile-sections';

describe('profile section rules', () => {
  it('flags an end date before the start date', () => {
    expect(dateOrderProblem('2022-05-01', '2021-01-01')).toContain('must not be before');
    expect(dateOrderProblem('2022-05-01', '2022-05-01')).toBeNull();
    expect(dateOrderProblem(null, '2022-05-01')).toBeNull();
  });

  it('employment: a current job has no end date, a finished job has one', () => {
    expect(employmentRules({ current: true, endDate: null, startDate: '2020-01-01' })).toEqual([]);
    expect(employmentRules({ current: true, endDate: '2021-01-01', startDate: '2020-01-01' })).toEqual(['A current job must not have an end date.']);
    expect(employmentRules({ current: false, endDate: null, startDate: '2020-01-01' })[0]).toContain('Enter an end date');
    expect(employmentRules({ current: false, endDate: '2019-01-01', startDate: '2020-01-01' })[0]).toContain('must not be before');
  });
});
