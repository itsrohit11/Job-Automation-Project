import { describeRejections, formatDuration, formatInZone, formatUsd, isValidTime, runTone, safeHttpUrl, scoreTone, timeAgo, companyInitials, timeZoneNames } from './format';

describe('format helpers', () => {
  it('only lets http(s) links through, whatever the board put in the data', () => {
    expect(safeHttpUrl('https://boards.greenhouse.io/x/jobs/1')).toBe('https://boards.greenhouse.io/x/jobs/1');
    expect(safeHttpUrl('http://example.com')).toBe('http://example.com/');
    for (const bad of ['javascript:alert(1)', 'data:text/html,<script>1</script>', 'file:///etc/passwd', 'not a url', '', null, undefined]) {
      expect(safeHttpUrl(bad)).toBeNull();
    }
  });

  it('formats durations for people', () => {
    expect(formatDuration(null)).toBe('');
    expect(formatDuration(420)).toBe('420 ms');
    expect(formatDuration(2600)).toBe('2.6 s');
    expect(formatDuration(75000)).toBe('1 min 15 s');
  });

  it('turns rejection counts into a sentence, biggest first, and never throws on bad input', () => {
    expect(describeRejections('{"LOCATION":12,"ROLE":701}')).toBe('701 not one of your roles, 12 wrong location');
    expect(describeRejections('{"NEW_REASON":3}')).toBe('3 new_reason');
    expect(describeRejections(null)).toBe('');
    expect(describeRejections('not json')).toBe('');
  });

  it('maps run states to a tone', () => {
    expect(runTone('SUCCEEDED')).toBe('good');
    expect(runTone('PARTIAL')).toBe('warn');
    expect(runTone('FAILED')).toBe('bad');
    expect(runTone('TIMED_OUT')).toBe('bad');
    expect(runTone('RUNNING')).toBe('active');
    expect(runTone('whatever')).toBe('neutral');
  });

  it('validates 24-hour times', () => {
    for (const ok of ['09:00', '00:00', '23:59', ' 18:30 ']) expect(isValidTime(ok)).toBe(true);
    for (const bad of ['9:00', '24:00', '09:60', 'noon', '', '09:00:00']) expect(isValidTime(bad)).toBe(false);
  });

  it('shows a moment in the schedule\'s own time zone', () => {
    expect(formatInZone('2026-11-04T03:30:00Z', 'Asia/Kolkata')).toContain('09:00');
    expect(formatInZone('2026-11-04T03:30:00Z', 'UTC')).toContain('03:30');
    expect(formatInZone('2026-11-04T03:30:00Z', 'Not/AZone')).not.toBe('');
    expect(formatInZone(null, 'UTC')).toBe('');
    expect(formatInZone('garbage', 'UTC')).toBe('');
  });

  it('knows some time zone names', () => {
    expect(timeZoneNames().length).toBeGreaterThan(3);
  });

  it('groups match scores like the service does', () => {
    expect(scoreTone(90)).toBe('good');
    expect(scoreTone(75)).toBe('good');
    expect(scoreTone(74)).toBe('warn');
    expect(scoreTone(55)).toBe('warn');
    expect(scoreTone(54)).toBe('bad');
    expect(scoreTone(null)).toBe('none');
  });

  it('shows small dollar amounts with enough decimals', () => {
    expect(formatUsd(0.0048)).toBe('$0.0048');
    expect(formatUsd(4.2)).toBe('$4.20');
    expect(formatUsd(10)).toBe('$10.00');
    expect(formatUsd(null)).toBe('');
  });
});

describe('timeAgo', () => {
  const now = Date.parse('2026-12-23T12:00:00Z');
  it('uses the largest sensible unit', () => {
    expect(timeAgo('2026-12-23T11:59:40Z', now)).toBe('just now');
    expect(timeAgo('2026-12-23T11:15:00Z', now)).toBe('45 min ago');
    expect(timeAgo('2026-12-23T09:30:00Z', now)).toBe('2 h ago');
    expect(timeAgo('2026-12-22T11:00:00Z', now)).toBe('1 d ago');
    expect(timeAgo('2026-12-10T12:00:00Z', now)).toBe('13 d ago');
  });
  it('shows a date after 30 days, and nothing for a missing or broken value', () => {
    expect(timeAgo('2026-10-03T12:00:00Z', now)).toBe('3 Oct 2026');
    expect(timeAgo(null, now)).toBe('');
    expect(timeAgo('soon', now)).toBe('');
  });
  it('never shows a time in the future as negative (clock differences)', () => {
    expect(timeAgo('2026-12-23T12:00:05Z', now)).toBe('just now');
  });
});

describe('companyInitials', () => {
  it('takes one letter for one word and two for more', () => {
    expect(companyInitials('Stripe')).toBe('S');
    expect(companyInitials('morgan stanley')).toBe('MS');
    expect(companyInitials('JP Morgan Chase')).toBe('JM');
    expect(companyInitials('  ')).toBe('?');
    expect(companyInitials(null)).toBe('?');
  });
});
