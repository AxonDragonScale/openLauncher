'use strict';

const test = require('node:test');
const assert = require('node:assert/strict');
const fs = require('node:fs');
const os = require('node:os');
const path = require('node:path');
const crypto = require('node:crypto');

const playStore = require('./play-store');

function makeEphemeralCreds() {
  const { privateKey } = crypto.generateKeyPairSync('rsa', {
    modulusLength: 2048,
    privateKeyEncoding: { type: 'pkcs8', format: 'pem' },
    publicKeyEncoding: { type: 'spki', format: 'pem' },
  });
  return {
    client_email: 'test-publisher@example.iam.gserviceaccount.com',
    project_id: 'example-project',
    private_key: privateKey,
  };
}

function mockJsonResponse(status, payload) {
  return new Response(payload === undefined ? '' : JSON.stringify(payload), {
    status,
    headers: { 'Content-Type': 'application/json' },
  });
}

test('discoverLocales and readListing validate real fastlane metadata', () => {
  const locales = playStore.discoverLocales(playStore.FASTLANE_ANDROID_DIR);
  assert.deepEqual(locales, ['en-US', 'it-IT']);

  for (const locale of locales) {
    const listing = playStore.readListing(playStore.FASTLANE_ANDROID_DIR, locale);
    assert.ok(listing.title.length > 0 && listing.title.length <= playStore.MAX_TITLE_CHARS);
    assert.ok(
      listing.shortDescription.length > 0 &&
        listing.shortDescription.length <= playStore.MAX_SHORT_DESC_CHARS
    );
    assert.ok(
      listing.fullDescription.length > 0 &&
        listing.fullDescription.length <= playStore.MAX_FULL_DESC_CHARS
    );
  }
});

test('readReleaseNotes reads exact version, falls back to latest, and truncates to 500 chars', () => {
  const realNotes = playStore.readReleaseNotes(playStore.FASTLANE_ANDROID_DIR, ['en-US', 'it-IT'], 34);
  assert.equal(realNotes.length, 2);
  assert.equal(realNotes[0].language, 'en-US');
  assert.equal(realNotes[1].language, 'it-IT');
  assert.ok(realNotes[0].text.length <= 500);
  assert.ok(realNotes[1].text.length <= 500);

  const tmp = fs.mkdtempSync(path.join(os.tmpdir(), 'openlauncher-notes-'));
  try {
    const enDir = path.join(tmp, 'en-US', 'changelogs');
    const itDir = path.join(tmp, 'it-IT', 'changelogs');
    fs.mkdirSync(enDir, { recursive: true });
    fs.mkdirSync(itDir, { recursive: true });

    fs.writeFileSync(path.join(enDir, '10.txt'), 'Old release notes');
    fs.writeFileSync(path.join(enDir, '12.txt'), 'A'.repeat(600));
    fs.writeFileSync(path.join(itDir, '12.txt'), 'Note italiane');

    const fallbackNotes = playStore.readReleaseNotes(tmp, ['en-US', 'it-IT'], 99);
    assert.equal(fallbackNotes.length, 2);
    assert.equal(fallbackNotes[0].language, 'en-US');
    assert.equal(fallbackNotes[0].text.length, 500);
    assert.ok(fallbackNotes[0].text.endsWith('…'));
    assert.equal(fallbackNotes[1].language, 'it-IT');
    assert.equal(fallbackNotes[1].text, 'Note italiane');
  } finally {
    fs.rmSync(tmp, { recursive: true, force: true });
  }
});

test('resolveLocaleImages falls back to en-US and allows per-locale overrides', () => {
  const itImages = playStore.resolveLocaleImages(playStore.FASTLANE_ANDROID_DIR, 'it-IT');
  assert.ok(itImages.icon && itImages.icon.includes(`${path.sep}en-US${path.sep}`));
  assert.ok(
    itImages.featureGraphic && itImages.featureGraphic.includes(`${path.sep}en-US${path.sep}`)
  );
  assert.equal(itImages.phoneScreenshots.length, 8);

  const tmp = fs.mkdtempSync(path.join(os.tmpdir(), 'openlauncher-imgres-'));
  try {
    const enImg = path.join(tmp, 'en-US', 'images', 'phoneScreenshots');
    const itImg = path.join(tmp, 'it-IT', 'images', 'phoneScreenshots');
    fs.mkdirSync(enImg, { recursive: true });
    fs.mkdirSync(itImg, { recursive: true });
    fs.writeFileSync(path.join(tmp, 'en-US', 'images', 'icon.png'), 'en-icon');
    fs.writeFileSync(path.join(enImg, '1.png'), 'en-shot');
    fs.writeFileSync(path.join(itImg, '1.png'), 'it-shot');

    const resolved = playStore.resolveLocaleImages(tmp, 'it-IT');
    assert.ok(resolved.icon.includes(`${path.sep}en-US${path.sep}images${path.sep}icon.png`));
    assert.equal(resolved.phoneScreenshots.length, 1);
    assert.ok(resolved.phoneScreenshots[0].includes(`${path.sep}it-IT${path.sep}`));
  } finally {
    fs.rmSync(tmp, { recursive: true, force: true });
  }
});

test('parseBackgroundColor handles srgb, srgba, hex, and transparent pixels', () => {
  assert.equal(playStore.parseBackgroundColor('srgba(0,0,0,1)'), '#000000');
  assert.equal(playStore.parseBackgroundColor('srgb(18,18,20)'), '#121214');
  assert.equal(playStore.parseBackgroundColor('srgba(255,0,0,0)'), '#000000');
  assert.equal(playStore.parseBackgroundColor('#0E0F13'), '#0E0F13');
  assert.equal(playStore.parseBackgroundColor('#11223300'), '#000000');
  assert.equal(playStore.parseBackgroundColor('black'), '#000000');
  assert.equal(playStore.parseBackgroundColor('white'), '#FFFFFF');
});

test('preparePhoneScreenshot and prepareFeatureGraphic adapt real assets without mutating originals', () => {
  const im = playStore.detectImageMagick();
  const images = playStore.resolveLocaleImages(playStore.FASTLANE_ANDROID_DIR, 'en-US');
  const origHashes = new Map();
  for (const shot of images.phoneScreenshots) {
    origHashes.set(
      shot,
      crypto.createHash('sha256').update(fs.readFileSync(shot)).digest('hex')
    );
  }

  const tmp = fs.mkdtempSync(path.join(os.tmpdir(), 'openlauncher-imtest-'));
  try {
    for (const shot of images.phoneScreenshots) {
      const prepared = playStore.preparePhoneScreenshot(im, shot, tmp);
      const outInfo = playStore.inspectImage(im, prepared.path);
      assert.equal(outInfo.width, 1080);
      assert.equal(outInfo.height, 1920);
      assert.equal(outInfo.hasAlpha, false);
      assert.ok(Math.max(outInfo.width, outInfo.height) <= Math.min(outInfo.width, outInfo.height) * 2);
      assert.ok(prepared.size <= playStore.MAX_IMAGE_BYTES);
    }

    const fg = playStore.prepareFeatureGraphic(im, images.featureGraphic, tmp);
    assert.equal(fg.width, 1024);
    assert.equal(fg.height, 500);
    assert.ok(fg.size <= playStore.MAX_IMAGE_BYTES);

    for (const shot of images.phoneScreenshots) {
      const origInfo = playStore.inspectImage(im, shot);
      assert.equal(origInfo.width, 1080);
      assert.equal(origInfo.height, 1920);
      const newHash = crypto.createHash('sha256').update(fs.readFileSync(shot)).digest('hex');
      assert.equal(newHash, origHashes.get(shot));
    }
  } finally {
    fs.rmSync(tmp, { recursive: true, force: true });
  }
});

test('preparePhoneScreenshot pillarboxes tall (> 2:1) screenshots to 1080x2160 without alpha', () => {
  const { execFileSync } = require('child_process');
  const im = playStore.detectImageMagick();
  const tmp = fs.mkdtempSync(path.join(os.tmpdir(), 'openlauncher-talltest-'));
  try {
    const src = path.join(tmp, 'tall_input.png');
    const outDir = path.join(tmp, 'out');
    execFileSync(im.convertCmd, ['-size', '1080x2400', 'xc:#000000', src]);

    const prepared = playStore.preparePhoneScreenshot(im, src, outDir);
    const outInfo = playStore.inspectImage(im, prepared.path);
    assert.equal(outInfo.width, 1080);
    assert.equal(outInfo.height, 2160);
    assert.equal(outInfo.hasAlpha, false);
    assert.ok(prepared.size <= playStore.MAX_IMAGE_BYTES);
  } finally {
    fs.rmSync(tmp, { recursive: true, force: true });
  }
});

test('runTestConnection obtains token, creates edit, and deletes edit', async () => {
  const creds = makeEphemeralCreds();
  const calls = [];
  const mockFetch = async (url, init = {}) => {
    calls.push({ method: init.method || 'GET', url: String(url) });
    if (String(url).includes('oauth2.googleapis.com/token')) {
      return mockJsonResponse(200, { access_token: 'tok-123' });
    }
    if (String(url).endsWith('/edits') && init.method === 'POST') {
      return mockJsonResponse(200, { id: 'edit-999' });
    }
    if (String(url).endsWith('/edits/edit-999') && init.method === 'DELETE') {
      return mockJsonResponse(200, {});
    }
    throw new Error(`Unexpected call: ${init.method} ${url}`);
  };

  await playStore.runTestConnection({
    env: { PLAY_STORE_JSON_KEY: JSON.stringify(creds) },
    fetchImpl: mockFetch,
  });

  assert.deepEqual(
    calls.map((c) => `${c.method} ${c.url.replace(/^https:\/\/[^/]+/, '')}`),
    [
      'POST /token',
      `POST /androidpublisher/v3/applications/${playStore.PACKAGE_NAME}/edits`,
      `DELETE /androidpublisher/v3/applications/${playStore.PACKAGE_NAME}/edits/edit-999`,
    ]
  );
});

test('runUploadRelease with syncListing performs single atomic edit lifecycle', async () => {
  const creds = makeEphemeralCreds();
  const tmp = fs.mkdtempSync(path.join(os.tmpdir(), 'openlauncher-uploadtest-'));
  const dummyAab = path.join(tmp, 'test.aab');
  fs.writeFileSync(dummyAab, Buffer.from('fake-aab'));

  const calls = [];
  let trackBody = null;
  const mockFetch = async (url, init = {}) => {
    const u = String(url);
    const method = init.method || 'GET';
    calls.push({ method, url: u });

    if (u.includes('oauth2.googleapis.com/token')) {
      return mockJsonResponse(200, { access_token: 'tok-abc' });
    }
    if (u.endsWith('/edits') && method === 'POST') {
      return mockJsonResponse(200, { id: 'edit-42' });
    }
    if (u.includes('/edits/edit-42/bundles')) {
      return mockJsonResponse(200, { versionCode: 34 });
    }
    if (u.includes('/edits/edit-42/tracks/production') && method === 'PUT') {
      trackBody = JSON.parse(init.body);
      return mockJsonResponse(200, trackBody);
    }
    if (u.includes('/edits/edit-42/listings/') && method === 'PUT') {
      return mockJsonResponse(200, {});
    }
    if (u.includes('/edits/edit-42/listings/') && method === 'DELETE') {
      return mockJsonResponse(200, {});
    }
    if (u.includes('/upload/') && u.includes('/edits/edit-42/listings/') && method === 'POST') {
      return mockJsonResponse(200, { image: { id: 'img-1' } });
    }
    if (u.endsWith('/edits/edit-42:commit') && method === 'POST') {
      return mockJsonResponse(200, { id: 'edit-42' });
    }
    throw new Error(`Unexpected call: ${method} ${u}`);
  };

  try {
    await playStore.runUploadRelease({
      aabPath: dummyAab,
      track: 'production',
      status: 'completed',
      releaseName: '1.7.0',
      syncListing: true,
      env: { PLAY_STORE_JSON_KEY: JSON.stringify(creds) },
      fetchImpl: mockFetch,
    });

    assert.ok(trackBody);
    assert.equal(trackBody.track, 'production');
    assert.deepEqual(trackBody.releases[0].versionCodes, ['34']);
    assert.equal(trackBody.releases[0].name, '1.7.0');
    assert.equal(trackBody.releases[0].status, 'completed');
    assert.deepEqual(
      trackBody.releases[0].releaseNotes.map((n) => n.language),
      ['en-US', 'it-IT']
    );

    const paths = calls.map((c) => `${c.method} ${new URL(c.url).pathname}`);
    assert.ok(paths.includes(`POST /upload/androidpublisher/v3/applications/${playStore.PACKAGE_NAME}/edits/edit-42/bundles`));
    assert.ok(paths.includes(`PUT /androidpublisher/v3/applications/${playStore.PACKAGE_NAME}/edits/edit-42/listings/en-US`));
    assert.ok(paths.includes(`PUT /androidpublisher/v3/applications/${playStore.PACKAGE_NAME}/edits/edit-42/listings/it-IT`));
    assert.equal(paths.at(-1), `POST /androidpublisher/v3/applications/${playStore.PACKAGE_NAME}/edits/edit-42:commit`);
    assert.equal(paths.filter((p) => p.startsWith('POST ') && p.endsWith('/edits')).length, 1);
    assert.equal(paths.filter((p) => p.startsWith('DELETE ') && p.endsWith('/edits/edit-42')).length, 0);
  } finally {
    fs.rmSync(tmp, { recursive: true, force: true });
  }
});

test('runUploadRelease deletes edit session when track update fails', async () => {
  const creds = makeEphemeralCreds();
  const tmp = fs.mkdtempSync(path.join(os.tmpdir(), 'openlauncher-rollback-'));
  const dummyAab = path.join(tmp, 'test.aab');
  fs.writeFileSync(dummyAab, Buffer.from('fake-aab'));

  let deleted = false;
  const mockFetch = async (url, init = {}) => {
    const u = String(url);
    const method = init.method || 'GET';
    if (u.includes('oauth2.googleapis.com/token')) {
      return mockJsonResponse(200, { access_token: 'tok-abc' });
    }
    if (u.endsWith('/edits') && method === 'POST') {
      return mockJsonResponse(200, { id: 'edit-fail' });
    }
    if (u.includes('/edits/edit-fail/bundles')) {
      return mockJsonResponse(200, { versionCode: 34 });
    }
    if (u.includes('/edits/edit-fail/tracks/production')) {
      return mockJsonResponse(400, { error: { message: 'boom' } });
    }
    if (u.endsWith('/edits/edit-fail') && method === 'DELETE') {
      deleted = true;
      return mockJsonResponse(200, {});
    }
    throw new Error(`Unexpected call: ${method} ${u}`);
  };

  try {
    await assert.rejects(
      () =>
        playStore.runUploadRelease({
          aabPath: dummyAab,
          track: 'production',
          status: 'completed',
          env: { PLAY_STORE_JSON_KEY: JSON.stringify(creds) },
          fetchImpl: mockFetch,
        }),
      /Failed to update track/
    );
    assert.equal(deleted, true);
  } finally {
    fs.rmSync(tmp, { recursive: true, force: true });
  }
});

test('commitEdit retries once with changesNotSentForReview=true on matching 400 error', async () => {
  const urls = [];
  const mockFetch = async (url) => {
    urls.push(String(url));
    if (!String(url).includes('changesNotSentForReview=true')) {
      return mockJsonResponse(400, {
        error: {
          message: 'Changes cannot be sent for review automatically. Please set changesNotSentForReview to true.',
        },
      });
    }
    return mockJsonResponse(200, { id: 'edit-retry' });
  };

  await playStore.commitEdit('tok', 'edit-retry', mockFetch);
  assert.equal(urls.length, 2);
  assert.ok(urls[0].endsWith('/edits/edit-retry:commit'));
  assert.ok(urls[1].endsWith('/edits/edit-retry:commit?changesNotSentForReview=true'));
});
