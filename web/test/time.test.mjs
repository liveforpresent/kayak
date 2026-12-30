import assert from 'node:assert/strict';
import test from 'node:test';
import { addDays, daysBetween, defaultPeriod, formatPeriod, periodOf, timeOptions, toIso } from '../public/time.js';

test('BR-11 시각은 30분 간격으로 고르고 종료에만 24:00이 있다', () => {
  const options = timeOptions();
  assert.equal(options.length, 48);
  assert.deepEqual([options[0], options[1], options.at(-1)], ['00:00', '00:30', '23:30']);
  assert.equal(timeOptions({ includeMidnightEnd: true }).at(-1), '24:00');
});

test('입력한 시각은 한국 시간으로 보내고 24:00은 다음 날 00:00으로 바꾼다', () => {
  assert.equal(toIso('2027-01-05', '10:00'), '2027-01-05T10:00:00+09:00');
  assert.equal(toIso('2026-12-31', '24:00'), '2027-01-01T00:00:00+09:00');
});

test('BR-14 기본 시간은 PC의 시간대와 관계없이 지금이 속한 30분 구간부터 1시간이다', () => {
  const period = (utc) => Object.values(defaultPeriod(Date.parse(utc))).join(' ');
  assert.equal(period('2027-01-05T01:29:59Z'), '2027-01-05 10:00 2027-01-05 11:00');
  assert.equal(period('2027-01-05T01:30:00Z'), '2027-01-05 10:30 2027-01-05 11:30');
  assert.equal(period('2027-01-05T14:45:00Z'), '2027-01-05 23:30 2027-01-06 00:30');
});

test('예약 시간을 입력 칸의 값으로 바꿨다가 그대로 보낸다', () => {
  const [startAt, endAt] = ['2027-01-05T22:00:00+09:00', '2027-01-06T00:00:00+09:00'];
  const period = periodOf(startAt, endAt);
  assert.deepEqual([toIso(period.startDate, period.startTime), toIso(period.endDate, period.endTime)], [startAt, endAt]);
});

test('예약 시간을 요일과 함께 보여주고 자정에 끝나면 24:00으로 쓴다', () => {
  assert.equal(formatPeriod('2027-01-05T10:00:00+09:00', '2027-01-05T11:30:00+09:00'), '2027-01-05 (화) 10:00~11:30');
  assert.equal(formatPeriod('2027-01-05T22:00:00+09:00', '2027-01-06T00:00:00+09:00'), '2027-01-05 (화) 22:00~24:00');
  assert.equal(formatPeriod('2027-01-05T23:00:00+09:00', '2027-01-06T01:00:00+09:00'), '2027-01-05 (화) 23:00~2027-01-06 (수) 01:00');
});

test('날짜를 월과 연도를 넘겨 계산한다', () => {
  assert.equal(addDays('2026-12-31', 1), '2027-01-01');
  assert.equal(addDays('2027-03-01', -1), '2027-02-28');
  assert.equal(daysBetween('2026-12-31', '2027-01-02'), 2);
});
