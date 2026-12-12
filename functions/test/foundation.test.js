const test = require('node:test');
const assert = require('node:assert/strict');
const pkg = require('../package.json');
const config = require('../../firebase.json');

test('Functions runtime and local tooling agree on Node 22 and CommonJS', () => {
  assert.equal(process.versions.node.split('.')[0], '22');
  assert.equal(pkg.engines.node, '22');
  assert.equal(pkg.type, 'commonjs');
  assert.equal(config.functions.find(f => f.source === 'functions').runtime, 'nodejs22');
  assert.equal(typeof require('firebase-admin/app').initializeApp, 'function');
  assert.equal(typeof require('firebase-functions/v1').https.onCall, 'function');
});

test('local emulator profiles agree on shared ports', () => {
  const baseline = require('../../firebase.foundation.json');
  for (const [name, port] of Object.entries({ auth: 9099, firestore: 8080, functions: 5001 })) {
    assert.equal(config.emulators[name].port, port);
    if (name !== 'functions') assert.equal(baseline.emulators[name].port, port);
  }
});
