/* eslint-disable no-console */
/**
 * Copy Monaco Editor static assets into CRA public folder so it can be served offline.
 *
 * Source:   client/node_modules/monaco-editor/min/vs
 * Dest:     client/public/monaco/vs
 *
 * This enables @monaco-editor/loader to load "/monaco/vs/loader.js" locally.
 */

const fs = require('fs');
const path = require('path');

function ensureDirSync(dirPath) {
  fs.mkdirSync(dirPath, { recursive: true });
}

function copyDirSync(src, dest) {
  // Node 16+ supports fs.cpSync
  fs.cpSync(src, dest, { recursive: true });
}

function main() {
  const projectRoot = path.resolve(__dirname, '..');
  const srcVsDir = path.join(projectRoot, 'node_modules', 'monaco-editor', 'min', 'vs');
  const destVsDir = path.join(projectRoot, 'public', 'monaco', 'vs');

  if (!fs.existsSync(srcVsDir)) {
    console.error(`[copy-monaco-assets] Source directory not found: ${srcVsDir}`);
    console.error('[copy-monaco-assets] Did you install dependencies in client/?');
    process.exit(1);
  }

  // Clean destination to avoid stale files when monaco version changes.
  fs.rmSync(destVsDir, { recursive: true, force: true });
  ensureDirSync(path.dirname(destVsDir));
  copyDirSync(srcVsDir, destVsDir);

  // Sanity check for loader.js
  const loaderPath = path.join(destVsDir, 'loader.js');
  if (!fs.existsSync(loaderPath)) {
    console.error(`[copy-monaco-assets] Copy succeeded but loader.js missing at: ${loaderPath}`);
    process.exit(1);
  }

  console.log(`[copy-monaco-assets] Copied Monaco assets to: ${destVsDir}`);
}

main();


