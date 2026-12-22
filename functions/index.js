'use strict';

const { onDocumentCreated, onDocumentUpdated } = require('firebase-functions/v2/firestore');
const { initializeApp } = require('firebase-admin/app');
const { getFirestore } = require('firebase-admin/firestore');
const { getMessaging } = require('firebase-admin/messaging');
const { pickRecipient, buildPayload, deadTokenIndexes } = require('./lib/push');

initializeApp();
const db = getFirestore();

/** New message -> high-priority data push to the partner's phones so the overlay can wake up. */
exports.onMessageCreated = onDocumentCreated('pairs/{pairId}/messages/{messageId}', async (event) => {
  const snap = event.data;
  if (!snap) return;
  const { pairId, messageId } = event.params;
  const message = snap.data();

  const pair = (await db.doc(`pairs/${pairId}`).get()).data();
  const recipient = pickRecipient(pair, message.senderId);
  if (!recipient) return;

  const tokenDocs = (await db.collection(`users/${recipient}/tokens`).get()).docs;
  const tokens = tokenDocs.map((d) => d.get('token')).filter(Boolean);
  if (tokens.length === 0) return;

  const result = await getMessaging().sendEachForMulticast(buildPayload(tokens, pairId, messageId));
  const dead = deadTokenIndexes(result.responses);
  await Promise.all(dead.map((i) => tokenDocs[i].ref.delete()));
});

/** When a pair ends, delete its conversation for good. */
exports.onPairEnded = onDocumentUpdated('pairs/{pairId}', async (event) => {
  const before = event.data.before.data();
  const after = event.data.after.data();
  if (!before || !after || before.status === 'ended' || after.status !== 'ended') return;
  const ref = db.doc(`pairs/${event.params.pairId}`);
  await db.recursiveDelete(ref.collection('messages'));
  await db.recursiveDelete(ref.collection('presence'));
});
