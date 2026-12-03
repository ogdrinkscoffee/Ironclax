import test from 'node:test';
import assert from 'node:assert/strict';
import {
  BUTTON_STYLE_STORAGE_KEY,
  applyButtonStyleToDocument,
  loadInitialButtonStyle,
} from './buttonStyle.js';

test('loadInitialButtonStyle defaults to 3d when no window or invalid state exists', () => {
  // In node environment without window, should return '3d'
  assert.equal(loadInitialButtonStyle(), '3d');
});

test('BUTTON_STYLE_STORAGE_KEY is stable across versions', () => {
  assert.equal(BUTTON_STYLE_STORAGE_KEY, 'kioskos_button_style_v1');
});

test('applyButtonStyleToDocument gracefully handles node/SSR without crashing', () => {
  assert.doesNotThrow(() => {
    applyButtonStyleToDocument('3d');
    applyButtonStyleToDocument('2d');
  });
});
