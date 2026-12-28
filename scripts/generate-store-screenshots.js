#!/usr/bin/env node
'use strict';

/**
 * generate-store-screenshots.js
 *
 * Renders the 8 framed Google Play Store phone screenshots (1080x1920,
 * 24-bit RGB PNG without alpha) from raw captures in scripts/store-assets/raw/
 * using OpenLauncher's bundled Roboto Mono fonts.
 *
 * Usage:
 *   node scripts/generate-store-screenshots.js [--out-dir <dir>] [--preview <path>]
 */

const fs = require('fs');
const os = require('os');
const path = require('path');
const { execFileSync } = require('child_process');

const REPO_ROOT = path.resolve(__dirname, '..');
const RAW_DIR = path.join(REPO_ROOT, 'scripts', 'store-assets', 'raw');
const DEFAULT_OUT_DIR = path.join(
  REPO_ROOT,
  'fastlane',
  'metadata',
  'android',
  'en-US',
  'images',
  'phoneScreenshots'
);

const FONTS = {
  light: path.join(REPO_ROOT, 'app', 'src', 'main', 'res', 'font', 'roboto_mono_light.ttf'),
  regular: path.join(REPO_ROOT, 'app', 'src', 'main', 'res', 'font', 'roboto_mono_regular.ttf'),
  bold: path.join(REPO_ROOT, 'app', 'src', 'main', 'res', 'font', 'roboto_mono_bold.ttf'),
};

const PHONE_PRESETS = {
  full: {
    outerWidth: 700,
    bezel: 13,
    outerRadius: 54,
    innerRadius: 41,
    top: 354,
    cameraSize: 14,
    cameraTop: 19,
    powerTop: 320,
    powerHeight: 74,
    volumeTop: 432,
    volumeHeight: 142,
  },
  'macro-wave': {
    outerWidth: 964,
    bezel: 16,
    outerRadius: 68,
    innerRadius: 52,
    top: 400,
    cameraSize: 18,
    cameraTop: 26,
    powerTop: 420,
    powerHeight: 96,
    volumeTop: 560,
    volumeHeight: 186,
  },
  'macro-widget': {
    outerWidth: 900,
    bezel: 15,
    outerRadius: 64,
    innerRadius: 49,
    top: 384,
    cameraSize: 16,
    cameraTop: 24,
    powerTop: 398,
    powerHeight: 90,
    volumeTop: 528,
    volumeHeight: 174,
  },
  'macro-bottom': {
    outerWidth: 856,
    bezel: 15,
    outerRadius: 61,
    innerRadius: 46,
    bottomY: 1440,
    cameraSize: 15,
    cameraTop: 22,
    powerTop: 382,
    powerHeight: 86,
    volumeTop: 508,
    volumeHeight: 165,
  },
  'macro-search': {
    outerWidth: 880,
    bezel: 15,
    outerRadius: 62,
    innerRadius: 47,
    top: 392,
    cameraSize: 16,
    cameraTop: 24,
    powerTop: 390,
    powerHeight: 88,
    volumeTop: 518,
    volumeHeight: 170,
  },
  'macro-settings': {
    outerWidth: 820,
    bezel: 14,
    outerRadius: 59,
    innerRadius: 45,
    top: 392,
    cameraSize: 15,
    cameraTop: 22,
    powerTop: 365,
    powerHeight: 82,
    volumeTop: 485,
    volumeHeight: 158,
  },
};

const SLIDES = [
  {
    outName: '1_home.png',
    rawName: 'home_v17.png',
    index: '01',
    label: 'HOME',
    headline: 'Your home,<br>without the noise.',
    subcopy: 'Widgets, quick chips, media, and Ask Gemini.',
    preset: 'full',
  },
  {
    outName: '2_wave_rail.png',
    rawName: '3_alphabet_rail.png',
    index: '02',
    label: 'WAVE RAIL',
    headline: 'Reach any app<br>with one thumb.',
    subcopy: 'Glide the right edge for the A-Z wave.',
    preset: 'macro-wave',
  },
  {
    outName: '3_widgets.png',
    rawName: '1_home.png',
    index: '03',
    label: 'WIDGETS',
    headline: 'Your widgets,<br>right on Home.',
    subcopy: 'Built-in to-dos and Android widgets, clean.',
    preset: 'macro-widget',
  },
  {
    outName: '4_media_assistant.png',
    rawName: 'home_v17.png',
    index: '04',
    label: 'MEDIA & GEMINI',
    headline: 'Media & Gemini,<br>always in reach.',
    subcopy: 'Quick chips, playback controls, and AI below.',
    preset: 'macro-bottom',
    copyPosition: 'bottom',
  },
  {
    outName: '5_folder_notifications.png',
    rawName: '2_folder_notifications.png',
    index: '05',
    label: 'FOLDERS',
    headline: 'Calm folders,<br>inline previews.',
    subcopy: 'Read notifications inside folders, on demand.',
    preset: 'full',
  },
  {
    outName: '6_search.png',
    rawName: '5_search_brave.png',
    index: '06',
    label: 'SEARCH',
    headline: 'Apps, shortcuts,<br>and web in one tap.',
    subcopy: 'Fuzzy search with instant browser handoff.',
    preset: 'macro-search',
  },
  {
    outName: '7_app_shortcuts.png',
    rawName: '4_app_shortcuts.png',
    index: '07',
    label: 'SHORTCUTS',
    headline: 'Pin shortcuts.<br>Hide the clutter.',
    subcopy: 'Rename, swap icons, or pin any app action.',
    preset: 'full',
  },
  {
    outName: '8_privacy_settings.png',
    rawName: '6_settings.png',
    index: '08',
    label: 'PRIVACY',
    headline: 'Zero ads.<br>Zero internet.',
    subcopy: 'Open-source GPL-3.0. No tracking, ever.',
    preset: 'macro-settings',
  },
];

function parseArgs(argv) {
  let outDir = DEFAULT_OUT_DIR;
  let previewPath = null;

  for (let i = 0; i < argv.length; i += 1) {
    const arg = argv[i];
    if (arg === '--out-dir') {
      if (!argv[i + 1]) throw new Error('Missing value for --out-dir');
      outDir = path.resolve(argv[i + 1]);
      i += 1;
    } else if (arg === '--preview') {
      if (!argv[i + 1]) throw new Error('Missing value for --preview');
      previewPath = path.resolve(argv[i + 1]);
      i += 1;
    } else if (arg === '--help' || arg === '-h') {
      console.log(
        'Usage: node scripts/generate-store-screenshots.js [--out-dir <dir>] [--preview <path>]'
      );
      process.exit(0);
    } else {
      throw new Error(`Unknown argument: ${arg}`);
    }
  }

  return { outDir, previewPath };
}

function detectChrome() {
  const candidates = [
    process.env.CHROME_PATH,
    '/Applications/Google Chrome.app/Contents/MacOS/Google Chrome',
    'google-chrome',
    'chromium',
  ].filter(Boolean);

  for (const candidate of candidates) {
    if (path.isAbsolute(candidate)) {
      if (fs.existsSync(candidate)) return candidate;
      continue;
    }
    try {
      const resolved = execFileSync('which', [candidate], { encoding: 'utf8' }).trim();
      if (resolved) return resolved;
    } catch (_) {
      // Try next candidate.
    }
  }

  throw new Error(
    'Could not find Google Chrome or Chromium. Set CHROME_PATH to the browser binary.'
  );
}

function detectImageMagick() {
  try {
    execFileSync('magick', ['-version'], { stdio: 'ignore' });
    return { convertCmd: 'magick', identifyCmd: 'magick', identifyPrefix: ['identify'] };
  } catch (_) {
    // Fall back to ImageMagick 6.
  }

  try {
    execFileSync('convert', ['-version'], { stdio: 'ignore' });
    execFileSync('identify', ['-version'], { stdio: 'ignore' });
    return { convertCmd: 'convert', identifyCmd: 'identify', identifyPrefix: [] };
  } catch (_) {
    throw new Error('ImageMagick is required (magick or convert/identify).');
  }
}

function inspectDimensions(im, filePath) {
  const args = [...im.identifyPrefix, '-format', '%w %h', `${filePath}[0]`];
  const output = execFileSync(im.identifyCmd, args, { encoding: 'utf8' }).trim();
  const [wStr, hStr] = output.split(/\s+/);
  const width = Number(wStr);
  const height = Number(hStr);
  if (!Number.isFinite(width) || !Number.isFinite(height) || width <= 0 || height <= 0) {
    throw new Error(`Invalid dimensions for ${filePath}: ${output}`);
  }
  return { width, height };
}

function toFileUrl(filePath) {
  return `file://${encodeURI(filePath)}`;
}

function buildHtml(im, slide) {
  const phone = PHONE_PRESETS[slide.preset];
  if (!phone) {
    throw new Error(`Unknown phone preset: ${slide.preset}`);
  }
  const rawPath = path.join(RAW_DIR, slide.rawName);
  if (!fs.existsSync(rawPath)) {
    throw new Error(`Missing raw screenshot: ${rawPath}`);
  }

  const rawDims = inspectDimensions(im, rawPath);
  const innerWidth = phone.outerWidth - phone.bezel * 2;
  const innerHeight = Math.round((innerWidth * rawDims.height) / rawDims.width);
  const outerHeight = innerHeight + phone.bezel * 2;
  const left = Math.round((1080 - phone.outerWidth) / 2);
  const isBottomCopy = slide.copyPosition === 'bottom';
  const phoneTop =
    typeof phone.bottomY === 'number' ? phone.bottomY - outerHeight : phone.top;
  const copyTop = isBottomCopy ? 1520 : 64;

  return `<!DOCTYPE html>
<html lang="en">
<head>
<meta charset="utf-8">
<style>
  @font-face {
    font-family: 'Roboto Mono';
    src: url('${toFileUrl(FONTS.light)}') format('truetype');
    font-weight: 300;
    font-style: normal;
  }
  @font-face {
    font-family: 'Roboto Mono';
    src: url('${toFileUrl(FONTS.regular)}') format('truetype');
    font-weight: 400;
    font-style: normal;
  }
  @font-face {
    font-family: 'Roboto Mono';
    src: url('${toFileUrl(FONTS.bold)}') format('truetype');
    font-weight: 700;
    font-style: normal;
  }

  * {
    box-sizing: border-box;
    margin: 0;
    padding: 0;
  }

  html, body {
    width: 1080px;
    height: 1920px;
    overflow: hidden;
    background: #121214;
    color: #F4F4F6;
    font-family: 'Roboto Mono', monospace;
    -webkit-font-smoothing: antialiased;
    text-rendering: geometricPrecision;
  }

  .canvas {
    position: relative;
    width: 1080px;
    height: 1920px;
    background: #121214;
    overflow: hidden;
  }

  .grain {
    position: absolute;
    inset: 0;
    width: 1080px;
    height: 1920px;
    opacity: 0.025;
    pointer-events: none;
    z-index: 1;
  }

  .copy {
    position: absolute;
    top: ${copyTop}px;
    left: 84px;
    right: 84px;
    z-index: 2;
  }

  .meta {
    display: flex;
    justify-content: space-between;
    align-items: center;
    padding-bottom: 18px;
    border-bottom: 1px solid rgba(255, 255, 255, 0.10);
    font-size: 19px;
    font-weight: 400;
    letter-spacing: 0.16em;
    color: #84848F;
    line-height: 1;
  }

  .headline {
    margin-top: 34px;
    font-size: 52px;
    font-weight: 400;
    line-height: 1.18;
    letter-spacing: -0.035em;
    color: #F4F4F6;
  }

  .subcopy {
    margin-top: 20px;
    font-size: 24px;
    font-weight: 400;
    line-height: 1.45;
    letter-spacing: -0.015em;
    color: #9C9CA6;
  }

  .phone-wrap {
    position: absolute;
    top: ${phoneTop}px;
    left: ${left}px;
    width: ${phone.outerWidth}px;
    height: ${outerHeight}px;
    z-index: 2;
  }

  .phone-frame {
    position: relative;
    width: ${phone.outerWidth}px;
    height: ${outerHeight}px;
    padding: ${phone.bezel}px;
    border-radius: ${phone.outerRadius}px;
    background: linear-gradient(180deg, #27272C 0%, #1C1C20 45%, #16161A 100%);
    box-shadow:
      inset 0 1px 0 rgba(255, 255, 255, 0.22),
      inset 0 0 0 1px rgba(255, 255, 255, 0.10),
      0 40px 90px rgba(0, 0, 0, 0.72),
      0 10px 28px rgba(0, 0, 0, 0.50);
  }

  .btn-power,
  .btn-volume {
    position: absolute;
    right: -3px;
    width: 3px;
    background: linear-gradient(180deg, #34343B 0%, #242429 100%);
    border-radius: 0 2px 2px 0;
    box-shadow: inset -1px 0 0 rgba(255, 255, 255, 0.12);
  }

  .btn-power {
    top: ${phone.powerTop}px;
    height: ${phone.powerHeight}px;
  }

  .btn-volume {
    top: ${phone.volumeTop}px;
    height: ${phone.volumeHeight}px;
  }

  .screen {
    position: relative;
    width: ${innerWidth}px;
    height: ${innerHeight}px;
    border-radius: ${phone.innerRadius}px;
    background: #000000;
    overflow: hidden;
    box-shadow: 0 0 0 1px rgba(255, 255, 255, 0.06);
  }

  .screen img {
    display: block;
    width: ${innerWidth}px;
    height: ${innerHeight}px;
    object-fit: cover;
    object-position: top center;
  }

  .camera-dot {
    position: absolute;
    top: ${phone.cameraTop}px;
    left: 50%;
    transform: translateX(-50%);
    width: ${phone.cameraSize}px;
    height: ${phone.cameraSize}px;
    border-radius: 50%;
    background: #0B0B0D;
    border: 1px solid rgba(255, 255, 255, 0.06);
    box-shadow: inset 0 1px 2px rgba(0, 0, 0, 0.9);
    z-index: 3;
  }
</style>
</head>
<body>
  <div class="canvas">
    <svg class="grain" viewBox="0 0 1080 1920" xmlns="http://www.w3.org/2000/svg" preserveAspectRatio="none">
      <filter id="monoGrain">
        <feTurbulence type="fractalNoise" baseFrequency="0.82" numOctaves="3" stitchTiles="stitch" />
        <feColorMatrix type="saturate" values="0" />
      </filter>
      <rect width="1080" height="1920" filter="url(#monoGrain)" />
    </svg>

    <div class="copy">
      <div class="meta">
        <span>${slide.index}</span>
        <span>${slide.label}</span>
      </div>
      <div class="headline">${slide.headline}</div>
      <div class="subcopy">${slide.subcopy}</div>
    </div>

    <div class="phone-wrap">
      <div class="btn-power"></div>
      <div class="btn-volume"></div>
      <div class="phone-frame">
        <div class="screen">
          ${isBottomCopy ? '' : '<div class="camera-dot"></div>'}
          <img src="${toFileUrl(rawPath)}" alt="${slide.label}">
        </div>
      </div>
    </div>
  </div>
</body>
</html>
`;
}

function renderSlide(chromePath, im, slide, workDir) {
  const base = path.basename(slide.outName, '.png');
  const htmlPath = path.join(workDir, `${base}.html`);
  const rawPng = path.join(workDir, `${base}.raw.png`);
  const finalPng = path.join(workDir, slide.outName);

  fs.writeFileSync(htmlPath, buildHtml(im, slide), 'utf8');

  execFileSync(
    chromePath,
    [
      '--headless=new',
      '--disable-gpu',
      '--hide-scrollbars',
      '--force-device-scale-factor=1',
      '--window-size=1080,1920',
      '--virtual-time-budget=2000',
      `--screenshot=${rawPng}`,
      toFileUrl(htmlPath),
    ],
    { stdio: 'pipe' }
  );

  execFileSync(
    im.convertCmd,
    [rawPng, '-alpha', 'remove', '-alpha', 'off', '-type', 'TrueColor', `PNG24:${finalPng}`],
    { stdio: 'pipe' }
  );

  return finalPng;
}

function buildContactSheet(im, slidePaths, previewPath, workDir) {
  fs.mkdirSync(path.dirname(previewPath), { recursive: true });
  const tileW = 360;
  const tileH = 640;
  const gutter = 24;
  const cols = 4;
  const bg = '#0A0A0C';
  const rowWidth = tileW * cols + gutter * (cols - 1);

  const thumbs = slidePaths.map((p, idx) => {
    const t = path.join(workDir, `thumb_${idx}.png`);
    execFileSync(
      im.convertCmd,
      [p, '-filter', 'Lanczos', '-resize', `${tileW}x${tileH}!`, t],
      { stdio: 'pipe' }
    );
    return t;
  });

  const rows = [];
  for (let i = 0; i < thumbs.length; i += cols) {
    const slice = thumbs.slice(i, i + cols);
    const args = [];
    slice.forEach((thumb, j) => {
      if (j > 0) {
        args.push('(', '-size', `${gutter}x${tileH}`, `xc:${bg}`, ')');
      }
      args.push(thumb);
    });
    const rowPath = path.join(workDir, `row_${rows.length}.png`);
    args.push('+append', '-background', bg, '-gravity', 'center', '-extent', `${rowWidth}x${tileH}`, rowPath);
    execFileSync(im.convertCmd, args, { stdio: 'pipe' });
    rows.push(rowPath);
  }

  const finalArgs = [];
  rows.forEach((rowPath, idx) => {
    if (idx > 0) {
      finalArgs.push('(', '-size', `${rowWidth}x${gutter}`, `xc:${bg}`, ')');
    }
    finalArgs.push(rowPath);
  });
  finalArgs.push(
    '-append',
    '-bordercolor',
    bg,
    '-border',
    `${gutter}x${gutter}`,
    '-alpha',
    'remove',
    '-alpha',
    'off',
    '-type',
    'TrueColor',
    `PNG24:${previewPath}`
  );
  execFileSync(im.convertCmd, finalArgs, { stdio: 'pipe' });
}

function main() {
  const { outDir, previewPath } = parseArgs(process.argv.slice(2));
  const chromePath = detectChrome();
  const im = detectImageMagick();

  for (const [key, fontPath] of Object.entries(FONTS)) {
    if (!fs.existsSync(fontPath)) {
      throw new Error(`Missing font (${key}): ${fontPath}`);
    }
  }

  const workDir = fs.mkdtempSync(path.join(os.tmpdir(), 'openlauncher-store-'));
  try {
    const stagedPaths = SLIDES.map((slide) => renderSlide(chromePath, im, slide, workDir));

    fs.mkdirSync(outDir, { recursive: true });
    const keepNames = new Set(SLIDES.map((s) => s.outName));
    for (const existing of fs.readdirSync(outDir)) {
      if (/\.png$/i.test(existing) && !keepNames.has(existing)) {
        fs.unlinkSync(path.join(outDir, existing));
      }
    }

    const finalPaths = stagedPaths.map((staged) => {
      const dest = path.join(outDir, path.basename(staged));
      fs.copyFileSync(staged, dest);
      return dest;
    });

    if (previewPath) {
      buildContactSheet(im, finalPaths, previewPath, workDir);
    }

    const identifyArgs = [
      ...im.identifyPrefix,
      '-format',
      '%f: %wx%h %[channels]\n',
      ...finalPaths,
    ];
    if (previewPath) identifyArgs.push(previewPath);
    const info = execFileSync(im.identifyCmd, identifyArgs, { encoding: 'utf8' });
    process.stdout.write(info);
  } finally {
    fs.rmSync(workDir, { recursive: true, force: true });
  }
}

main();
