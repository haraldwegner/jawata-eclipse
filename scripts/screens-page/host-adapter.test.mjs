// The Eclipse adapter against the port it answers: every call answered or declared not yet, nothing named that the port does not have, each
// crossing the bridge the way the port classifies it. Run by scripts/test-build-screens-page.sh on the package this plug-in is built from.
import { test } from 'node:test';
import assert from 'node:assert/strict';
import { pathToFileURL } from 'node:url';
import { ANSWERED, NOT_YET, createEclipsePort } from './host-adapter.js';

const { HOST_VARIABLES, PORT_CALLS } = await import(pathToFileURL(process.env.JAWATA_SCREENS_DIST).href);

// the adapter sets the theme on the page's root element
const root = { dataset: {}, style: { props: {}, setProperty(name, value) { this.props[name] = value; } } };
globalThis.document = { documentElement: root };

/** A bridge that records what crossed it and answers the theme. */
function fakeBridge() {
  const sent = [];
  return { sent, call(op) { sent.push(op); return op.call === 'theme' ? { theme: 'dark', background: '#111111', foreground: '#eeeeee', font: 'x', fontSize: '9pt' } : null; } };
}

test('every call of the port is answered or declared not yet, and in only one list', () => {
  const names = Object.keys(PORT_CALLS).sort();
  assert.deepEqual([...ANSWERED, ...NOT_YET].sort(), names, 'the two lists together are the port');
  assert.equal(new Set([...ANSWERED, ...NOT_YET]).size, names.length, 'no call is in both');
});

test('the calls this adapter answers are the calls the Java host names, so neither side is told "not a call this page may make"', async () => {
  const { readFileSync, readdirSync } = await import('node:fs');
  const folder = new URL('../../bundles/org.jawata.eclipse.screens/src/org/jawata/eclipse/screens/', import.meta.url);
  const java = readdirSync(folder).filter(file => file.endsWith('.java')).map(file => readFileSync(new URL(file, folder), 'utf8')).join('\n');
  const named = [...java.matchAll(/"(\w+)", new ScreenCall\(/g)].map(m => m[1]).sort();
  assert.deepEqual(named, ANSWERED.filter(name => name !== 'theme').sort(), 'every screen names its calls; the theme is the host\'s own line');
});

test('the adapter has a function for every call of the port', () => {
  const { port } = createEclipsePort(fakeBridge());
  for (const name of Object.keys(PORT_CALLS)) {
    assert.equal(typeof port[name], 'function', name);
  }
});

test('a call declared not yet says so and sends nothing', async () => {
  const bridge = fakeBridge();
  const { port } = createEclipsePort(bridge);
  for (const name of NOT_YET) {
    await assert.rejects(port[name](), /not answered by this version/, name);
  }
  assert.deepEqual(bridge.sent, []);
});

test('the theme is answered at once and given to the page', () => {
  const { port } = createEclipsePort(fakeBridge());
  assert.equal(PORT_CALLS.theme.kind, 'at-once');
  assert.equal(port.theme(), 'dark', 'a value, not a promise');
  assert.equal(root.dataset.theme, 'dark');
  assert.equal(root.style.props['--screen-background'], '#111111');
});

test('a call classified as a promise crosses with a ticket and ends with the answer for that ticket', async () => {
  const bridge = fakeBridge();
  const { port, receive } = createEclipsePort(bridge);
  assert.equal(PORT_CALLS.fieldStatus.kind, 'promise');
  const first = port.fieldStatus();
  const second = port.fieldSetSilence(true);
  const [one, two] = bridge.sent;
  assert.equal(one.call, 'fieldStatus');
  assert.deepEqual(two.args, { silenced: true });
  assert.notEqual(one.ticket, two.ticket);
  receive({ kind: 'answer', ticket: two.ticket, ok: true, value: 'second' });
  receive({ kind: 'answer', ticket: one.ticket, ok: true, value: 'first' });
  assert.equal(await first, 'first');
  assert.equal(await second, 'second');
});

test('a failed call rejects with the host\'s words', async () => {
  const bridge = fakeBridge();
  const { port, receive } = createEclipsePort(bridge);
  const call = port.fieldStatus();
  receive({ kind: 'answer', ticket: bridge.sent[0].ticket, ok: false, error: 'no engine' });
  await assert.rejects(call, /no engine/);
});

test('a theme event from the host restyles the page', () => {
  const { receive } = createEclipsePort(fakeBridge());
  receive({ kind: 'theme', theme: 'light', background: '#fafafa', foreground: '#000000', accent: '#3366cc', font: 'x', fontSize: '9pt' });
  assert.equal(root.dataset.theme, 'light');
  assert.equal(root.style.props['--screen-background'], '#fafafa');
  assert.equal(root.style.props['--screen-accent'], '#3366cc', 'the accent is the host\'s');
});

test('a store action crosses as its verb and arguments, which the Java host checks against its own list', async () => {
  const bridge = fakeBridge();
  const { port, receive } = createEclipsePort(bridge);
  const wipe = port.experienceVerb('wipe', {});
  const save = port.saveDialog({ title: 'Export memory store', name: 'x.json', extensions: ['json'] });
  assert.deepEqual(bridge.sent.map(({ call, args }) => ({ call, args })), [
    { call: 'experienceVerb', args: { verb: 'wipe', args: {} } },
    { call: 'saveDialog', args: { options: { title: 'Export memory store', name: 'x.json', extensions: ['json'] } } },
  ]);
  receive({ kind: 'answer', ticket: bridge.sent[0].ticket, ok: true, value: { cancelled: true } });
  receive({ kind: 'answer', ticket: bridge.sent[1].ticket, ok: true, value: null });
  assert.deepEqual(await wipe, { cancelled: true });
  assert.equal(await save, null, 'a cancelled dialog is null, as the port says');
});

test('a full theme sets exactly the style names the screens declare a host sets, and no other', () => {
  root.style.props = {};
  const { receive } = createEclipsePort(fakeBridge());
  receive({ kind: 'theme', theme: 'dark', background: '#111111', foreground: '#eeeeee', accent: '#3366cc', font: 'x', fontSize: '9pt' });
  assert.deepEqual(Object.keys(root.style.props).sort(), [...HOST_VARIABLES].sort());
});
