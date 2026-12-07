import assert from 'node:assert/strict';
import fs from 'node:fs';
import vm from 'node:vm';

const scope = 'https://example.test/ChatGPTBackup/';
const sibling = 'https://example.test/Iris/';
const prefix = 'chatgptbackup-shell-v4:' + encodeURIComponent(scope) + ':';
const foreignPrefix = 'chatgptbackup-shell-v4:' + encodeURIComponent(sibling) + ':';
const calls = {};
const deleted = [];
let files, opened, put;
const cache = {
  async addAll(paths) { files = Array.from(paths); },
  async put(req) { put = req.url; },
  async match(req) { return req.url.endsWith('/app.js') ? 'offline app' : undefined; }
};
let fetchMode = 'online';
vm.runInNewContext(fs.readFileSync('sw.js','utf8'), {
  URL, Set,
  self: {
    registration: { scope },
    addEventListener(type, listener) { calls[type] = listener; },
    skipWaiting() { throw new Error('Must not force updates on open archive sessions'); },
    clients: { claim() { throw new Error('Must not take over open sessions'); } }
  },
  caches: {
    async open(key) { opened = key; return cache; },
    async keys() { return [prefix + 'old', opened, foreignPrefix + 'old', 'iris-v1', 'chatgptbackup-shell-v3']; },
    async delete(key) { deleted.push(key); }
  },
  async fetch() {
    if (fetchMode === 'offline') throw new Error('No network');
    return { ok: true, type: 'basic', redirected: false, clone() { return 'cloned'; } };
  }
});
const lifecycle = name => new Promise(resolve => calls[name]({ waitUntil: resolve }));
await lifecycle('install');
assert.equal(files.length, 8);
assert.ok(files.every(file => file.startsWith(scope)));
await lifecycle('activate');
assert.deepEqual(deleted, [prefix + 'old']);

function dispatch(url, method = 'GET') {
  let response;
  calls.fetch({ request: { url, method }, respondWith(result) { response = result; } });
  return response;
}
assert.equal(dispatch(sibling+'app.js'), undefined);
assert.equal(dispatch(scope+'app.js','POST'), undefined);
assert.equal(dispatch(scope+'private-export.json'), undefined);
assert.equal(dispatch(scope+'app.js?private=1'), undefined);
assert.equal((await dispatch(scope+'app.js')).ok, true);
assert.equal(put, scope+'app.js');
fetchMode = 'offline';
assert.equal(await dispatch(scope+'app.js'), 'offline app');
console.log('PASS: updates wait for existing sessions; sibling caches untouched; scoped offline fallback works.');
