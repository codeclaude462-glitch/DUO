'use strict';

/** The other member of an active pair, or null when there is nobody to notify. */
function pickRecipient(pair, senderId) {
  if (!pair || pair.status !== 'active' || !Array.isArray(pair.members)) return null;
  if (!pair.members.includes(senderId)) return null;
  return pair.members.find((m) => m !== senderId) || null;
}

/**
 * The push carries NO message text. It only tells the phone to wake up and read the message from
 * Firestore, so conversation content never passes through FCM.
 */
function buildPayload(tokens, pairId, messageId) {
  return {
    tokens,
    data: { type: 'message', pairId, messageId },
    android: { priority: 'high', ttl: 60 * 1000 },
  };
}

const DEAD_TOKEN_CODES = new Set([
  'messaging/registration-token-not-registered',
  'messaging/invalid-registration-token',
  'messaging/invalid-argument',
]);

/** Indexes of tokens FCM says will never work again, so they can be deleted. */
function deadTokenIndexes(responses) {
  const out = [];
  responses.forEach((r, i) => {
    if (!r.success && r.error && DEAD_TOKEN_CODES.has(r.error.code)) out.push(i);
  });
  return out;
}

module.exports = { pickRecipient, buildPayload, deadTokenIndexes };
