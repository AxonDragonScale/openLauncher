#!/usr/bin/env node
'use strict';

/**
 * play-store.js
 *
 * Zero-dependency Google Play Developer API v3 publisher for OpenLauncher.
 * Uses fastlane/metadata/android/ as the single source of truth shared with F-Droid,
 * adapting phone screenshots on the fly to Google Play's 2:1 max aspect ratio and
 * 24-bit RGB requirement without touching the original F-Droid assets.
 *
 * Commands:
 *   node scripts/play-store.js test
 *   node scripts/play-store.js sync-listing [--dry-run] [--output-dir <dir>]
 *   node scripts/play-store.js upload-release --aab <path> [--track production]
 *     [--status completed] [--release-name <name>] [--sync-listing] [--dry-run]
 *
 * Requires PLAY_STORE_JSON_KEY in the environment for non-dry-run API calls.
 */

const fs = require('fs');
const os = require('os');
const path = require('path');
const crypto = require('crypto');
const { execFileSync } = require('child_process');

const PACKAGE_NAME = 'io.github.bonfiglioalessio.openlauncher';
const DEFAULT_LOCALE = 'en-US';
const REPO_ROOT = path.resolve(__dirname, '..');
const FASTLANE_ANDROID_DIR = path.join(REPO_ROOT, 'fastlane', 'metadata', 'android');
const BUILD_GRADLE_PATH = path.join(REPO_ROOT, 'app', 'build.gradle.kts');

const MAX_TITLE_CHARS = 30;
const MAX_SHORT_DESC_CHARS = 80;
const MAX_FULL_DESC_CHARS = 4000;
const MAX_RELEASE_NOTES_CHARS = 500;
const MAX_SCREENSHOTS = 8;
const MAX_IMAGE_BYTES = 8 * 1024 * 1024;
const TARGET_PORTRAIT_WIDTH = 1080;
const TARGET_PORTRAIT_HEIGHT = 2160;
const TARGET_LANDSCAPE_WIDTH = 2160;
const TARGET_LANDSCAPE_HEIGHT = 1080;
const MIN_SCREENSHOT_SIDE = 320;
const MAX_SCREENSHOT_SIDE = 3840;
const FEATURE_GRAPHIC_WIDTH = 1024;
const FEATURE_GRAPHIC_HEIGHT = 500;

const API_BASE = `https://androidpublisher.googleapis.com/androidpublisher/v3/applications/${PACKAGE_NAME}`;
const UPLOAD_BASE = `https://androidpublisher.googleapis.com/upload/androidpublisher/v3/applications/${PACKAGE_NAME}`;
const TOKEN_URL = 'https://oauth2.googleapis.com/token';
const ANDROID_PUBLISHER_SCOPE = 'https://www.googleapis.com/auth/androidpublisher';

const ALLOWED_STATUSES = ['completed', 'draft', 'inProgress', 'halted'];
const TRACK_PATTERN = /^[a-zA-Z0-9._-]+$/;
const IMAGE_EXTENSIONS = new Set(['.png', '.jpg', '.jpeg']);

function getServiceAccountCredentials(env = process.env) {
  const raw = env.PLAY_STORE_JSON_KEY;
  if (!raw || !raw.trim()) {
    throw new Error('PLAY_STORE_JSON_KEY environment variable is missing or empty.');
  }
  let parsed;
  try {
    parsed = JSON.parse(raw);
  } catch (err) {
    throw new Error(`PLAY_STORE_JSON_KEY is not valid JSON: ${err.message}`);
  }
  if (!parsed || typeof parsed !== 'object' || !parsed.client_email || !parsed.private_key) {
    throw new Error('PLAY_STORE_JSON_KEY is missing required fields (client_email, private_key).');
  }
  return parsed;
}

async function readResponseBody(res) {
  const text = await res.text();
  if (!text) return { text: '', json: null };
  try {
    return { text, json: JSON.parse(text) };
  } catch (_) {
    return { text, json: null };
  }
}

async function getAccessToken(creds, fetchImpl = fetch) {
  const now = Math.floor(Date.now() / 1000);
  const header = Buffer.from(JSON.stringify({ alg: 'RS256', typ: 'JWT' })).toString('base64url');
  const claimSet = Buffer.from(
    JSON.stringify({
      iss: creds.client_email,
      scope: ANDROID_PUBLISHER_SCOPE,
      aud: TOKEN_URL,
      exp: now + 3600,
      iat: now,
    })
  ).toString('base64url');

  const signer = crypto.createSign('RSA-SHA256');
  signer.update(`${header}.${claimSet}`);
  const signature = signer.sign(creds.private_key, 'base64url');
  const assertion = `${header}.${claimSet}.${signature}`;

  const res = await fetchImpl(TOKEN_URL, {
    method: 'POST',
    headers: { 'Content-Type': 'application/x-www-form-urlencoded' },
    body: new URLSearchParams({
      grant_type: 'urn:ietf:params:oauth:grant-type:jwt-bearer',
      assertion,
    }),
  });
  const body = await readResponseBody(res);
  if (!res.ok || !body.json || !body.json.access_token) {
    throw new Error(`Failed to obtain Google OAuth2 access token (HTTP ${res.status}): ${body.text}`);
  }
  return body.json.access_token;
}

async function createEdit(token, fetchImpl = fetch) {
  const res = await fetchImpl(`${API_BASE}/edits`, {
    method: 'POST',
    headers: {
      Authorization: `Bearer ${token}`,
      'Content-Type': 'application/json',
    },
    body: JSON.stringify({}),
  });
  const body = await readResponseBody(res);
  if (!res.ok || !body.json || !body.json.id) {
    throw new Error(`Failed to create Play edit session (HTTP ${res.status}): ${body.text}`);
  }
  return body.json.id;
}

async function deleteEdit(token, editId, fetchImpl = fetch) {
  try {
    const res = await fetchImpl(`${API_BASE}/edits/${encodeURIComponent(editId)}`, {
      method: 'DELETE',
      headers: { Authorization: `Bearer ${token}` },
    });
    if (!res.ok && res.status !== 404) {
      const body = await readResponseBody(res);
      console.warn(`Warning: failed to delete edit ${editId} (HTTP ${res.status}): ${body.text}`);
    }
  } catch (err) {
    console.warn(`Warning: error deleting edit ${editId}: ${err.message}`);
  }
}

async function commitEdit(token, editId, fetchImpl = fetch) {
  const url = `${API_BASE}/edits/${encodeURIComponent(editId)}:commit`;
  const res = await fetchImpl(url, {
    method: 'POST',
    headers: { Authorization: `Bearer ${token}` },
  });
  const body = await readResponseBody(res);
  if (res.ok) {
    return body.json || {};
  }

  if (res.status === 400 && body.text.includes('changesNotSentForReview')) {
    console.log('Retrying commit with changesNotSentForReview=true...');
    const retryRes = await fetchImpl(`${url}?changesNotSentForReview=true`, {
      method: 'POST',
      headers: { Authorization: `Bearer ${token}` },
    });
    const retryBody = await readResponseBody(retryRes);
    if (!retryRes.ok) {
      throw new Error(
        `Failed to commit Play edit with changesNotSentForReview=true (HTTP ${retryRes.status}): ${retryBody.text}`
      );
    }
    console.log('Committed edit without auto-sending changes for review.');
    return retryBody.json || {};
  }

  throw new Error(`Failed to commit Play edit (HTTP ${res.status}): ${body.text}`);
}

async function uploadBundle(token, editId, aabPath, fetchImpl = fetch) {
  const buffer = fs.readFileSync(aabPath);
  const url = `${UPLOAD_BASE}/edits/${encodeURIComponent(editId)}/bundles?uploadType=media`;
  const res = await fetchImpl(url, {
    method: 'POST',
    headers: {
      Authorization: `Bearer ${token}`,
      'Content-Type': 'application/octet-stream',
    },
    body: buffer,
  });
  const body = await readResponseBody(res);
  if (!res.ok || !body.json || body.json.versionCode === undefined) {
    throw new Error(`Failed to upload AAB bundle (HTTP ${res.status}): ${body.text}`);
  }
  return body.json;
}

async function updateTrack(
  token,
  editId,
  { track, versionCode, status, releaseName, releaseNotes },
  fetchImpl = fetch
) {
  const release = {
    versionCodes: [String(versionCode)],
    status,
  };
  if (releaseName && String(releaseName).trim()) {
    release.name = String(releaseName).trim();
  }
  if (Array.isArray(releaseNotes) && releaseNotes.length > 0) {
    release.releaseNotes = releaseNotes;
  }
  const payload = {
    track,
    releases: [release],
  };

  const url = `${API_BASE}/edits/${encodeURIComponent(editId)}/tracks/${encodeURIComponent(track)}`;
  const res = await fetchImpl(url, {
    method: 'PUT',
    headers: {
      Authorization: `Bearer ${token}`,
      'Content-Type': 'application/json',
    },
    body: JSON.stringify(payload),
  });
  const body = await readResponseBody(res);
  if (!res.ok) {
    throw new Error(`Failed to update track "${track}" (HTTP ${res.status}): ${body.text}`);
  }
  return body.json || payload;
}

async function updateListingTexts(token, editId, locale, listing, fetchImpl = fetch) {
  const url = `${API_BASE}/edits/${encodeURIComponent(editId)}/listings/${encodeURIComponent(locale)}`;
  const res = await fetchImpl(url, {
    method: 'PUT',
    headers: {
      Authorization: `Bearer ${token}`,
      'Content-Type': 'application/json',
    },
    body: JSON.stringify({
      language: locale,
      title: listing.title,
      shortDescription: listing.shortDescription,
      fullDescription: listing.fullDescription,
    }),
  });
  const body = await readResponseBody(res);
  if (!res.ok) {
    throw new Error(`Failed to update listing text for ${locale} (HTTP ${res.status}): ${body.text}`);
  }
  return body.json || {};
}

async function deleteAllImages(token, editId, locale, imageType, fetchImpl = fetch) {
  const url = `${API_BASE}/edits/${encodeURIComponent(editId)}/listings/${encodeURIComponent(locale)}/${encodeURIComponent(imageType)}`;
  const res = await fetchImpl(url, {
    method: 'DELETE',
    headers: { Authorization: `Bearer ${token}` },
  });
  if (!res.ok && res.status !== 404) {
    const body = await readResponseBody(res);
    throw new Error(
      `Failed to clear ${imageType} images for ${locale} (HTTP ${res.status}): ${body.text}`
    );
  }
}

async function uploadImage(token, editId, locale, imageType, imagePath, fetchImpl = fetch) {
  const buffer = fs.readFileSync(imagePath);
  const ext = path.extname(imagePath).toLowerCase();
  const mimeType = ext === '.png' ? 'image/png' : 'image/jpeg';
  const url = `${UPLOAD_BASE}/edits/${encodeURIComponent(editId)}/listings/${encodeURIComponent(locale)}/${encodeURIComponent(imageType)}?uploadType=media`;
  const res = await fetchImpl(url, {
    method: 'POST',
    headers: {
      Authorization: `Bearer ${token}`,
      'Content-Type': mimeType,
    },
    body: buffer,
  });
  const body = await readResponseBody(res);
  if (!res.ok) {
    throw new Error(
      `Failed to upload ${imageType} (${path.basename(imagePath)}) for ${locale} (HTTP ${res.status}): ${body.text}`
    );
  }
  return body.json || {};
}

function discoverLocales(fastlaneDir = FASTLANE_ANDROID_DIR) {
  if (!fs.existsSync(fastlaneDir)) {
    throw new Error(`Fastlane metadata directory not found: ${fastlaneDir}`);
  }
  const entries = fs.readdirSync(fastlaneDir, { withFileTypes: true });
  const locales = entries
    .filter((entry) => entry.isDirectory())
    .map((entry) => entry.name)
    .filter((locale) => {
      const dir = path.join(fastlaneDir, locale);
      return (
        fs.existsSync(path.join(dir, 'title.txt')) &&
        fs.existsSync(path.join(dir, 'short_description.txt')) &&
        fs.existsSync(path.join(dir, 'full_description.txt'))
      );
    });

  locales.sort((a, b) => {
    if (a === DEFAULT_LOCALE) return -1;
    if (b === DEFAULT_LOCALE) return 1;
    return a.localeCompare(b);
  });

  if (locales.length === 0) {
    throw new Error(`No valid locale directories found in ${fastlaneDir}`);
  }
  return locales;
}

function readListing(fastlaneDir, locale) {
  const dir = path.join(fastlaneDir, locale);
  const title = fs.readFileSync(path.join(dir, 'title.txt'), 'utf8').trim();
  const shortDescription = fs.readFileSync(path.join(dir, 'short_description.txt'), 'utf8').trim();
  const fullDescription = fs.readFileSync(path.join(dir, 'full_description.txt'), 'utf8').trim();

  if (!title) {
    throw new Error(`Empty title.txt for locale ${locale}`);
  }
  if (title.length > MAX_TITLE_CHARS) {
    throw new Error(
      `title.txt for ${locale} exceeds ${MAX_TITLE_CHARS} characters (${title.length})`
    );
  }
  if (!shortDescription) {
    throw new Error(`Empty short_description.txt for locale ${locale}`);
  }
  if (shortDescription.length > MAX_SHORT_DESC_CHARS) {
    throw new Error(
      `short_description.txt for ${locale} exceeds ${MAX_SHORT_DESC_CHARS} characters (${shortDescription.length})`
    );
  }
  if (!fullDescription) {
    throw new Error(`Empty full_description.txt for locale ${locale}`);
  }
  if (fullDescription.length > MAX_FULL_DESC_CHARS) {
    throw new Error(
      `full_description.txt for ${locale} exceeds ${MAX_FULL_DESC_CHARS} characters (${fullDescription.length})`
    );
  }

  return { title, shortDescription, fullDescription };
}

function readVersionCodeFromGradle(gradlePath = BUILD_GRADLE_PATH) {
  const content = fs.readFileSync(gradlePath, 'utf8');
  const match = content.match(/^\s*versionCode\s*=\s*(\d+)\b/m);
  if (!match) {
    throw new Error(`Could not find versionCode in ${gradlePath}`);
  }
  return Number(match[1]);
}

function truncateReleaseNotes(text, locale) {
  if (text.length <= MAX_RELEASE_NOTES_CHARS) {
    return text;
  }
  console.warn(
    `Warning: changelog for ${locale} is ${text.length} chars (max ${MAX_RELEASE_NOTES_CHARS}); truncating.`
  );
  return text.slice(0, MAX_RELEASE_NOTES_CHARS - 1) + '…';
}

function readReleaseNotes(fastlaneDir, locales, versionCode) {
  const notes = [];
  const targetName = `${versionCode}.txt`;

  for (const locale of locales) {
    const changelogsDir = path.join(fastlaneDir, locale, 'changelogs');
    if (!fs.existsSync(changelogsDir)) {
      continue;
    }

    const exactPath = path.join(changelogsDir, targetName);
    let chosenPath = null;
    if (fs.existsSync(exactPath)) {
      chosenPath = exactPath;
    } else {
      const candidates = fs
        .readdirSync(changelogsDir)
        .filter((file) => /^\d+\.txt$/.test(file))
        .map((file) => ({ file, code: Number(file.slice(0, -4)) }))
        .sort((a, b) => b.code - a.code);
      if (candidates.length > 0) {
        chosenPath = path.join(changelogsDir, candidates[0].file);
        console.warn(
          `Warning: missing changelog ${targetName} for ${locale}; falling back to ${candidates[0].file}.`
        );
      }
    }

    if (!chosenPath) continue;
    const raw = fs.readFileSync(chosenPath, 'utf8').trim();
    if (!raw) continue;
    notes.push({
      language: locale,
      text: truncateReleaseNotes(raw, locale),
    });
  }

  return notes;
}

function findFirstImageByBaseName(dir, baseNames) {
  if (!fs.existsSync(dir)) return null;
  for (const base of baseNames) {
    for (const ext of IMAGE_EXTENSIONS) {
      const candidate = path.join(dir, `${base}${ext}`);
      if (fs.existsSync(candidate) && fs.statSync(candidate).isFile()) {
        return candidate;
      }
    }
  }
  return null;
}

function listImagesInDir(dir) {
  if (!fs.existsSync(dir)) return [];
  return fs
    .readdirSync(dir)
    .filter((file) => IMAGE_EXTENSIONS.has(path.extname(file).toLowerCase()))
    .sort((a, b) => a.localeCompare(b, undefined, { numeric: true }))
    .map((file) => path.join(dir, file))
    .filter((filePath) => fs.statSync(filePath).isFile());
}

function resolveLocaleImages(fastlaneDir, locale, fallbackLocale = DEFAULT_LOCALE) {
  const localeImages = path.join(fastlaneDir, locale, 'images');
  const fallbackImages = path.join(fastlaneDir, fallbackLocale, 'images');

  const iconCandidate = path.join(localeImages, 'icon.png');
  const fallbackIcon = path.join(fallbackImages, 'icon.png');
  const icon = fs.existsSync(iconCandidate)
    ? iconCandidate
    : fs.existsSync(fallbackIcon)
      ? fallbackIcon
      : null;

  const featureGraphic =
    findFirstImageByBaseName(localeImages, ['featureGraphic']) ||
    findFirstImageByBaseName(fallbackImages, ['featureGraphic']);

  let phoneScreenshots = listImagesInDir(path.join(localeImages, 'phoneScreenshots'));
  if (phoneScreenshots.length === 0 && locale !== fallbackLocale) {
    phoneScreenshots = listImagesInDir(path.join(fallbackImages, 'phoneScreenshots'));
  }
  if (phoneScreenshots.length > MAX_SCREENSHOTS) {
    console.warn(
      `Warning: ${locale} has ${phoneScreenshots.length} phone screenshots; capping at ${MAX_SCREENSHOTS}.`
    );
    phoneScreenshots = phoneScreenshots.slice(0, MAX_SCREENSHOTS);
  }

  return { icon, featureGraphic, phoneScreenshots };
}

function detectImageMagick() {
  try {
    execFileSync('magick', ['-version'], { stdio: 'ignore' });
    return {
      convertCmd: 'magick',
      identifyCmd: 'magick',
      identifyPrefix: ['identify'],
      version: 7,
    };
  } catch (_) {
    // Fall back to ImageMagick 6 tools (typical on Ubuntu runners).
  }

  try {
    execFileSync('convert', ['-version'], { stdio: 'ignore' });
    execFileSync('identify', ['-version'], { stdio: 'ignore' });
    return {
      convertCmd: 'convert',
      identifyCmd: 'identify',
      identifyPrefix: [],
      version: 6,
    };
  } catch (_) {
    throw new Error(
      'ImageMagick is required to prepare Play Store images. Install imagemagick (magick or convert/identify).'
    );
  }
}

function toHexByte(value, isPercent) {
  const num = Number(value);
  if (!Number.isFinite(num)) return '00';
  const scaled = isPercent ? Math.round((num / 100) * 255) : Math.round(num);
  const clamped = Math.max(0, Math.min(255, scaled));
  return clamped.toString(16).padStart(2, '0').toUpperCase();
}

function parseBackgroundColor(pixelStr) {
  if (!pixelStr) return '#000000';
  const trimmed = pixelStr.trim();

  const rgbaMatch = trimmed.match(
    /^s?rgba?\(\s*([\d.]+)(%?)\s*,\s*([\d.]+)(%?)\s*,\s*([\d.]+)(%?)(?:\s*,\s*([\d.]+)(%?))?\s*\)$/i
  );
  if (rgbaMatch) {
    if (rgbaMatch[7] !== undefined) {
      const alpha = Number(rgbaMatch[7]);
      if (alpha === 0) return '#000000';
    }
    const r = toHexByte(rgbaMatch[1], rgbaMatch[2] === '%');
    const g = toHexByte(rgbaMatch[3], rgbaMatch[4] === '%');
    const b = toHexByte(rgbaMatch[5], rgbaMatch[6] === '%');
    return `#${r}${g}${b}`;
  }

  const grayMatch = trimmed.match(/^graya?\(\s*([\d.]+)(%?)(?:\s*,\s*([\d.]+)(%?))?\s*\)$/i);
  if (grayMatch) {
    if (grayMatch[3] !== undefined && Number(grayMatch[3]) === 0) {
      return '#000000';
    }
    const v = toHexByte(grayMatch[1], grayMatch[2] === '%');
    return `#${v}${v}${v}`;
  }

  const hexMatch = trimmed.match(/^#([0-9a-f]{6})([0-9a-f]{2})?$/i);
  if (hexMatch) {
    if (hexMatch[2] && hexMatch[2].toUpperCase() === '00') {
      return '#000000';
    }
    return `#${hexMatch[1].toUpperCase()}`;
  }

  const lower = trimmed.toLowerCase();
  if (lower === 'black') return '#000000';
  if (lower === 'white') return '#FFFFFF';
  return '#000000';
}

function inspectImage(im, filePath) {
  const args = [
    ...im.identifyPrefix,
    '-format',
    '%w|%h|%[channels]|%[pixel:p{0,0}]',
    `${filePath}[0]`,
  ];
  const output = execFileSync(im.identifyCmd, args, { encoding: 'utf8' }).trim();
  const parts = output.split('|');
  if (parts.length < 3) {
    throw new Error(`Unexpected ImageMagick identify output for ${filePath}: ${output}`);
  }
  const width = Number(parts[0]);
  const height = Number(parts[1]);
  const channels = parts[2] || '';
  const pixel = parts[3] || '';
  if (!Number.isFinite(width) || !Number.isFinite(height) || width <= 0 || height <= 0) {
    throw new Error(`Invalid dimensions for ${filePath}: ${output}`);
  }
  const hasAlpha = /a/i.test(channels);
  const backgroundColor = parseBackgroundColor(pixel);
  return { width, height, hasAlpha, backgroundColor, channels };
}

function preparePhoneScreenshot(im, srcPath, outDir) {
  fs.mkdirSync(outDir, { recursive: true });
  const info = inspectImage(im, srcPath);
  const outName = `${path.basename(srcPath, path.extname(srcPath))}.png`;
  const outPath = path.join(outDir, outName);

  const args = [srcPath];
  if (info.height > info.width * 2) {
    args.push(
      '-filter',
      'Lanczos',
      '-resize',
      `${TARGET_PORTRAIT_WIDTH}x${TARGET_PORTRAIT_HEIGHT}`,
      '-background',
      info.backgroundColor,
      '-gravity',
      'center',
      '-extent',
      `${TARGET_PORTRAIT_WIDTH}x${TARGET_PORTRAIT_HEIGHT}`
    );
  } else if (info.width > info.height * 2) {
    args.push(
      '-filter',
      'Lanczos',
      '-resize',
      `${TARGET_LANDSCAPE_WIDTH}x${TARGET_LANDSCAPE_HEIGHT}`,
      '-background',
      info.backgroundColor,
      '-gravity',
      'center',
      '-extent',
      `${TARGET_LANDSCAPE_WIDTH}x${TARGET_LANDSCAPE_HEIGHT}`
    );
  } else {
    args.push('-background', info.backgroundColor);
  }

  args.push('-alpha', 'remove', '-alpha', 'off', '-type', 'TrueColor', `PNG24:${outPath}`);
  execFileSync(im.convertCmd, args, { stdio: 'inherit' });

  const outInfo = inspectImage(im, outPath);
  const maxSide = Math.max(outInfo.width, outInfo.height);
  const minSide = Math.min(outInfo.width, outInfo.height);
  const size = fs.statSync(outPath).size;

  if (maxSide > minSide * 2) {
    throw new Error(
      `Prepared screenshot ${outPath} exceeds 2:1 ratio: ${outInfo.width}x${outInfo.height}`
    );
  }
  if (
    outInfo.width < MIN_SCREENSHOT_SIDE ||
    outInfo.width > MAX_SCREENSHOT_SIDE ||
    outInfo.height < MIN_SCREENSHOT_SIDE ||
    outInfo.height > MAX_SCREENSHOT_SIDE
  ) {
    throw new Error(
      `Prepared screenshot ${outPath} outside ${MIN_SCREENSHOT_SIDE}-${MAX_SCREENSHOT_SIDE}px bounds: ${outInfo.width}x${outInfo.height}`
    );
  }
  if (outInfo.hasAlpha) {
    throw new Error(`Prepared screenshot ${outPath} still has an alpha channel (${outInfo.channels})`);
  }
  if (size > MAX_IMAGE_BYTES) {
    throw new Error(`Prepared screenshot ${outPath} exceeds 8 MB (${size} bytes)`);
  }

  return { path: outPath, width: outInfo.width, height: outInfo.height, size, backgroundColor: info.backgroundColor };
}

function prepareFeatureGraphic(im, srcPath, outDir) {
  fs.mkdirSync(outDir, { recursive: true });
  const info = inspectImage(im, srcPath);
  let finalPath = srcPath;
  let finalInfo = info;

  if (info.hasAlpha) {
    const outName = `${path.basename(srcPath, path.extname(srcPath))}.png`;
    finalPath = path.join(outDir, outName);
    execFileSync(
      im.convertCmd,
      [srcPath, '-background', '#000000', '-alpha', 'remove', '-alpha', 'off', '-type', 'TrueColor', `PNG24:${finalPath}`],
      { stdio: 'inherit' }
    );
    finalInfo = inspectImage(im, finalPath);
  }

  const size = fs.statSync(finalPath).size;
  if (finalInfo.width !== FEATURE_GRAPHIC_WIDTH || finalInfo.height !== FEATURE_GRAPHIC_HEIGHT) {
    throw new Error(
      `Feature graphic ${finalPath} must be ${FEATURE_GRAPHIC_WIDTH}x${FEATURE_GRAPHIC_HEIGHT}, got ${finalInfo.width}x${finalInfo.height}`
    );
  }
  if (finalInfo.hasAlpha) {
    throw new Error(`Feature graphic ${finalPath} must not contain an alpha channel (${finalInfo.channels})`);
  }
  if (size > MAX_IMAGE_BYTES) {
    throw new Error(`Feature graphic ${finalPath} exceeds 8 MB (${size} bytes)`);
  }

  return { path: finalPath, width: finalInfo.width, height: finalInfo.height, size };
}

function prepareAllListings({
  fastlaneDir = FASTLANE_ANDROID_DIR,
  workDir,
  im = detectImageMagick(),
}) {
  const locales = discoverLocales(fastlaneDir);
  const prepared = [];

  for (const locale of locales) {
    const listing = readListing(fastlaneDir, locale);
    const rawImages = resolveLocaleImages(fastlaneDir, locale);
    const localeOutDir = path.join(workDir, locale);

    const featureGraphic = rawImages.featureGraphic
      ? prepareFeatureGraphic(im, rawImages.featureGraphic, localeOutDir)
      : null;

    const screenshotsOutDir = path.join(localeOutDir, 'phoneScreenshots');
    const phoneScreenshots = rawImages.phoneScreenshots.map((src) =>
      preparePhoneScreenshot(im, src, screenshotsOutDir)
    );

    prepared.push({
      locale,
      listing,
      icon: rawImages.icon,
      featureGraphic,
      phoneScreenshots,
    });
  }

  return prepared;
}

async function applyPreparedListings(token, editId, preparedListings, fetchImpl = fetch) {
  for (const entry of preparedListings) {
    console.log(`\n--- Syncing store listing: ${entry.locale} ---`);
    await updateListingTexts(token, editId, entry.locale, entry.listing, fetchImpl);
    console.log(`Updated text metadata (title: "${entry.listing.title}").`);

    if (entry.icon) {
      await deleteAllImages(token, editId, entry.locale, 'icon', fetchImpl);
      await uploadImage(token, editId, entry.locale, 'icon', entry.icon, fetchImpl);
      console.log(`Uploaded icon (${path.basename(entry.icon)}).`);
    }

    if (entry.featureGraphic) {
      await deleteAllImages(token, editId, entry.locale, 'featureGraphic', fetchImpl);
      await uploadImage(
        token,
        editId,
        entry.locale,
        'featureGraphic',
        entry.featureGraphic.path,
        fetchImpl
      );
      console.log(
        `Uploaded featureGraphic (${entry.featureGraphic.width}x${entry.featureGraphic.height}).`
      );
    }

    if (entry.phoneScreenshots.length > 0) {
      await deleteAllImages(token, editId, entry.locale, 'phoneScreenshots', fetchImpl);
      for (let i = 0; i < entry.phoneScreenshots.length; i += 1) {
        const shot = entry.phoneScreenshots[i];
        await uploadImage(token, editId, entry.locale, 'phoneScreenshots', shot.path, fetchImpl);
        console.log(
          `Uploaded phoneScreenshot ${i + 1}/${entry.phoneScreenshots.length}: ${path.basename(shot.path)} (${shot.width}x${shot.height}).`
        );
      }
    }
  }
}

function printListingSummary(preparedListings) {
  for (const entry of preparedListings) {
    console.log(
      `[${entry.locale}] title=${entry.listing.title.length}/${MAX_TITLE_CHARS}, ` +
        `short=${entry.listing.shortDescription.length}/${MAX_SHORT_DESC_CHARS}, ` +
        `full=${entry.listing.fullDescription.length}/${MAX_FULL_DESC_CHARS}, ` +
        `icon=${entry.icon ? path.basename(entry.icon) : 'none'}, ` +
        `featureGraphic=${entry.featureGraphic ? `${entry.featureGraphic.width}x${entry.featureGraphic.height}` : 'none'}, ` +
        `phoneScreenshots=${entry.phoneScreenshots.length}`
    );
    for (const shot of entry.phoneScreenshots) {
      console.log(
        `  - ${path.basename(shot.path)}: ${shot.width}x${shot.height}, ${(shot.size / 1024).toFixed(1)} KB, bg=${shot.backgroundColor}`
      );
    }
  }
}

async function runTestConnection({ env = process.env, fetchImpl = fetch } = {}) {
  const creds = getServiceAccountCredentials(env);
  console.log(`Service Account: ${creds.client_email}`);
  console.log(`Project ID: ${creds.project_id || 'unknown'}`);

  const token = await getAccessToken(creds, fetchImpl);
  console.log('OAuth2 access token obtained.');

  const editId = await createEdit(token, fetchImpl);
  console.log(`Created test edit session: ${editId}`);

  await deleteEdit(token, editId, fetchImpl);
  console.log('Deleted test edit session cleanly.');
  console.log(`ALL CHECKS PASSED for ${PACKAGE_NAME}.`);
  return { editId };
}

async function runSyncListing({
  dryRun = false,
  outputDir = null,
  fastlaneDir = FASTLANE_ANDROID_DIR,
  env = process.env,
  fetchImpl = fetch,
} = {}) {
  const ownsTempDir = !outputDir;
  const workDir = outputDir || fs.mkdtempSync(path.join(os.tmpdir(), 'openlauncher-play-'));

  try {
    const prepared = prepareAllListings({ fastlaneDir, workDir });
    printListingSummary(prepared);

    if (dryRun) {
      console.log('Dry run complete. No API calls were made.');
      return { dryRun: true, prepared };
    }

    const creds = getServiceAccountCredentials(env);
    const token = await getAccessToken(creds, fetchImpl);
    const editId = await createEdit(token, fetchImpl);
    console.log(`Created Play edit session: ${editId}`);

    try {
      await applyPreparedListings(token, editId, prepared, fetchImpl);
      await commitEdit(token, editId, fetchImpl);
      console.log('Store listing sync committed successfully.');
      return { dryRun: false, editId, prepared };
    } catch (err) {
      console.error(`Error during sync-listing: ${err.message}`);
      await deleteEdit(token, editId, fetchImpl);
      throw err;
    }
  } finally {
    if (ownsTempDir) {
      fs.rmSync(workDir, { recursive: true, force: true });
    }
  }
}

async function runUploadRelease({
  aabPath,
  track = 'production',
  status = 'completed',
  releaseName = '',
  syncListing = false,
  dryRun = false,
  outputDir = null,
  fastlaneDir = FASTLANE_ANDROID_DIR,
  gradlePath = BUILD_GRADLE_PATH,
  env = process.env,
  fetchImpl = fetch,
} = {}) {
  if (!aabPath || !fs.existsSync(aabPath)) {
    throw new Error(`AAB file not found: ${aabPath || '(not provided)'}`);
  }
  if (!TRACK_PATTERN.test(track)) {
    throw new Error(`Invalid track name: "${track}"`);
  }
  if (!ALLOWED_STATUSES.includes(status)) {
    throw new Error(
      `Invalid release status "${status}". Expected one of: ${ALLOWED_STATUSES.join(', ')}`
    );
  }

  const ownsTempDir = syncListing && !outputDir;
  const workDir = syncListing
    ? outputDir || fs.mkdtempSync(path.join(os.tmpdir(), 'openlauncher-play-'))
    : null;

  try {
    const locales = discoverLocales(fastlaneDir);
    const prepared = syncListing ? prepareAllListings({ fastlaneDir, workDir }) : null;

    if (dryRun) {
      const versionCode = readVersionCodeFromGradle(gradlePath);
      const releaseNotes = readReleaseNotes(fastlaneDir, locales, versionCode);
      const release = {
        versionCodes: [String(versionCode)],
        status,
      };
      if (releaseName && String(releaseName).trim()) {
        release.name = String(releaseName).trim();
      }
      if (releaseNotes.length > 0) {
        release.releaseNotes = releaseNotes;
      }
      const payload = { track, releases: [release] };
      console.log('Dry-run track payload:');
      console.log(JSON.stringify(payload, null, 2));
      if (prepared) {
        console.log('\nDry-run store listing summary:');
        printListingSummary(prepared);
      }
      console.log('Dry run complete. No API calls were made.');
      return { dryRun: true, payload, prepared };
    }

    const creds = getServiceAccountCredentials(env);
    const token = await getAccessToken(creds, fetchImpl);
    const editId = await createEdit(token, fetchImpl);
    console.log(`Created Play edit session: ${editId}`);

    try {
      console.log(`Uploading AAB: ${aabPath}`);
      const bundle = await uploadBundle(token, editId, aabPath, fetchImpl);
      const versionCode = bundle.versionCode;
      console.log(`Uploaded bundle with versionCode: ${versionCode}`);

      const releaseNotes = readReleaseNotes(fastlaneDir, locales, versionCode);
      console.log(
        `Prepared release notes for locales: ${releaseNotes.map((n) => n.language).join(', ') || 'none'}`
      );

      await updateTrack(
        token,
        editId,
        { track, versionCode, status, releaseName, releaseNotes },
        fetchImpl
      );
      console.log(`Updated track "${track}" (status: ${status}, versionCode: ${versionCode}).`);

      if (prepared) {
        await applyPreparedListings(token, editId, prepared, fetchImpl);
      }

      await commitEdit(token, editId, fetchImpl);
      console.log(`Published versionCode ${versionCode} to track "${track}" successfully.`);
      return { dryRun: false, editId, versionCode, releaseNotes, prepared };
    } catch (err) {
      console.error(`Error during upload-release: ${err.message}`);
      await deleteEdit(token, editId, fetchImpl);
      throw err;
    }
  } finally {
    if (ownsTempDir && workDir) {
      fs.rmSync(workDir, { recursive: true, force: true });
    }
  }
}

function parseCliArgs(argv) {
  const args = argv.slice(2);
  const command = args.shift();
  const options = {
    dryRun: false,
    syncListing: false,
    outputDir: null,
    aabPath: null,
    track: 'production',
    status: 'completed',
    releaseName: '',
  };

  while (args.length > 0) {
    const token = args.shift();
    switch (token) {
      case '--dry-run':
        options.dryRun = true;
        break;
      case '--sync-listing':
        options.syncListing = true;
        break;
      case '--output-dir':
        options.outputDir = args.shift() || '';
        if (!options.outputDir) throw new Error('--output-dir requires a value');
        break;
      case '--aab':
        options.aabPath = args.shift() || '';
        if (!options.aabPath) throw new Error('--aab requires a value');
        break;
      case '--track':
        options.track = args.shift() || '';
        if (!options.track) throw new Error('--track requires a value');
        break;
      case '--status':
        options.status = args.shift() || '';
        if (!options.status) throw new Error('--status requires a value');
        break;
      case '--release-name':
        options.releaseName = args.shift() || '';
        break;
      default:
        throw new Error(`Unknown argument: ${token}`);
    }
  }

  return { command, options };
}

async function main() {
  const { command, options } = parseCliArgs(process.argv);
  switch (command) {
    case 'test':
      await runTestConnection();
      break;
    case 'sync-listing':
      await runSyncListing({
        dryRun: options.dryRun,
        outputDir: options.outputDir,
      });
      break;
    case 'upload-release':
      await runUploadRelease({
        aabPath: options.aabPath,
        track: options.track,
        status: options.status,
        releaseName: options.releaseName,
        syncListing: options.syncListing,
        dryRun: options.dryRun,
        outputDir: options.outputDir,
      });
      break;
    default:
      throw new Error(
        'Usage: node scripts/play-store.js <test|sync-listing|upload-release> [options]'
      );
  }
}

if (require.main === module) {
  main().catch((err) => {
    console.error(`ERROR: ${err.message}`);
    process.exit(1);
  });
}

module.exports = {
  PACKAGE_NAME,
  DEFAULT_LOCALE,
  FASTLANE_ANDROID_DIR,
  BUILD_GRADLE_PATH,
  MAX_TITLE_CHARS,
  MAX_SHORT_DESC_CHARS,
  MAX_FULL_DESC_CHARS,
  MAX_RELEASE_NOTES_CHARS,
  MAX_SCREENSHOTS,
  MAX_IMAGE_BYTES,
  getServiceAccountCredentials,
  getAccessToken,
  createEdit,
  deleteEdit,
  commitEdit,
  uploadBundle,
  updateTrack,
  updateListingTexts,
  deleteAllImages,
  uploadImage,
  discoverLocales,
  readListing,
  readVersionCodeFromGradle,
  readReleaseNotes,
  resolveLocaleImages,
  detectImageMagick,
  parseBackgroundColor,
  inspectImage,
  preparePhoneScreenshot,
  prepareFeatureGraphic,
  prepareAllListings,
  runTestConnection,
  runSyncListing,
  runUploadRelease,
  parseCliArgs,
};
