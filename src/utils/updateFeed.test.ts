import assert from 'node:assert/strict';
import test from 'node:test';
import {
  DEFAULT_CANONICAL_FEED_ORIGIN,
  buildUpdateFeedPayload,
  resolveFeedOrigin,
} from './updateFeed';

test('resolveFeedOrigin defaults to canonical HTTPS origin', () => {
  assert.equal(resolveFeedOrigin({}), DEFAULT_CANONICAL_FEED_ORIGIN);
  assert.equal(DEFAULT_CANONICAL_FEED_ORIGIN, 'https://ironclax-os.freecode.page');
});

test('resolveFeedOrigin honors HTTPS envBaseUrl override and ignores insecure values', () => {
  assert.equal(
    resolveFeedOrigin({ envBaseUrl: 'https://updates.example.com/' }),
    'https://updates.example.com',
  );
  assert.equal(
    resolveFeedOrigin({ envBaseUrl: 'http://insecure.example.com' }),
    DEFAULT_CANONICAL_FEED_ORIGIN,
  );
});

test('resolveFeedOrigin refuses plain HTTP request headers and local hosts', () => {
  assert.equal(
    resolveFeedOrigin({ forwardedProto: 'http', forwardedHost: 'ironclax-os.freecode.page' }),
    DEFAULT_CANONICAL_FEED_ORIGIN,
  );
  assert.equal(
    resolveFeedOrigin({ forwardedProto: 'https', forwardedHost: 'localhost:3000' }),
    DEFAULT_CANONICAL_FEED_ORIGIN,
  );
  assert.equal(
    resolveFeedOrigin({ forwardedProto: 'https', forwardedHost: 'mirror.ironclax.example' }),
    'https://mirror.ironclax.example',
  );
});

test('buildUpdateFeedPayload includes apkUrl and optional trimmed notes', () => {
  const base = buildUpdateFeedPayload(
    {
      version: '2.0.3',
      versionCode: 21,
      sizeBytes: 1024,
      sha256: 'a'.repeat(64),
      generatedAt: '2026-01-01T00:00:00.000Z',
    },
    'https://ironclax-os.freecode.page/',
  );
  assert.equal(base.apkUrl, 'https://ironclax-os.freecode.page/downloads/IronclaxOS.apk');
  assert.equal(base.notes, undefined);

  const withNotes = buildUpdateFeedPayload(
    {
      version: '2.0.3',
      versionCode: 21,
      sizeBytes: 1024,
      sha256: 'a'.repeat(64),
      notes: '  Battery improvements and updater popup  ',
      generatedAt: '2026-01-01T00:00:00.000Z',
    },
    'https://ironclax-os.freecode.page',
  );
  assert.equal(withNotes.notes, 'Battery improvements and updater popup');
});
