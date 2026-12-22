'use strict';
const test = require('node:test');
const assert = require('node:assert');
const { pickRecipient, buildPayload, deadTokenIndexes } = require('../lib/push');

const pair = { status: 'active', members: ['alice', 'bob'] };

test('recipient is the other member', () => {
  assert.strictEqual(pickRecipient(pair, 'alice'), 'bob');
  assert.strictEqual(pickRecipient(pair, 'bob'), 'alice');
});

test('no recipient for pending, ended or missing pairs', () => {
  assert.strictEqual(pickRecipient({ ...pair, status: 'pending' }, 'alice'), null);
  assert.strictEqual(pickRecipient({ ...pair, status: 'ended' }, 'alice'), null);
  assert.strictEqual(pickRecipient(undefined, 'alice'), null);
});

test('a sender who is not in the pair notifies nobody', () => {
  assert.strictEqual(pickRecipient(pair, 'mallory'), null);
});

test('payload is data-only, high priority, and contains no message text', () => {
  const p = buildPayload(['t1', 't2'], 'pair1', 'msg1');
  assert.deepStrictEqual(p.data, { type: 'message', pairId: 'pair1', messageId: 'msg1' });
  assert.strictEqual(p.android.priority, 'high');
  assert.strictEqual(p.notification, undefined);
  assert.deepStrictEqual(p.tokens, ['t1', 't2']);
});

test('only permanently dead tokens are pruned', () => {
  const idx = deadTokenIndexes([
    { success: true },
    { success: false, error: { code: 'messaging/registration-token-not-registered' } },
    { success: false, error: { code: 'messaging/internal-error' } },
    { success: false, error: { code: 'messaging/invalid-registration-token' } },
  ]);
  assert.deepStrictEqual(idx, [1, 3]);
});
