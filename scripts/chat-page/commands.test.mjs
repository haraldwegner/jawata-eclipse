// Tests for the page's command table (commands.js), plan 28i: the Team / Single switch's command setTeamSingle.
// Run from the repository root: node --test scripts/chat-page/commands.test.mjs
// The bare import '@jawata/chat-core/view' is answered here by the chat's built chat-core (JAWATA_CHAT, default ../jawata-chat); nothing is
// written under the chat checkout.
import { test } from 'node:test';
import assert from 'node:assert/strict';
import { register } from 'node:module';
import path from 'node:path';
import { fileURLToPath, pathToFileURL } from 'node:url';

const here = path.dirname(fileURLToPath(import.meta.url));
const repository = path.resolve(here, '..', '..');
const chatRoot = process.env.JAWATA_CHAT ? path.resolve(process.env.JAWATA_CHAT) : path.resolve(repository, '..', 'jawata-chat');
const viewEntry = pathToFileURL(path.join(chatRoot, 'packages', 'chat-core', 'dist', 'view-entry.js')).href;

register('data:text/javascript,' + encodeURIComponent(`
const target = ${JSON.stringify(viewEntry)};
export async function resolve(specifier, context, nextResolve) {
  if (specifier === '@jawata/chat-core/view') return { url: target, shortCircuit: true };
  return nextResolve(specifier, context);
}`));

const { chatCommands, runCommand } = await import('./commands.js');

const engineMode = (currentValue) => ({
  id: 'mode', type: 'select', name: 'Mode', currentValue,
  options: [{ value: 'team', name: 'Team' }, { value: 'single', name: 'Single' }],
});

/** A fake chat whose agent last reported `session`; handle() records every intent the page sends. */
function fakeChat(session) {
  const handled = [];
  const chat = {
    flow: {},
    controller: {
      snapshot: () => ({ session }),
      handle: (op) => { handled.push(op); },
    },
  };
  return { chat, handled };
}

test('the table has the Team / Single command and no autonomy command', () => {
  const { chat } = fakeChat({ configOptions: [engineMode('team')] });
  const commands = chatCommands(chat);
  assert.equal(typeof commands.setTeamSingle, 'function');
  assert.equal('setAutonomy' in commands, false);
});

test('with no argument, at team, it sends single', async () => {
  const { chat, handled } = fakeChat({ configOptions: [engineMode('team')] });
  await chatCommands(chat).setTeamSingle({});
  assert.deepEqual(handled, [{ type: 'setConfigOption', configId: 'mode', value: 'single' }]);
});

test('with no argument, at single, it sends team', async () => {
  const { chat, handled } = fakeChat({ configOptions: [engineMode('single')] });
  await chatCommands(chat).setTeamSingle({});
  assert.deepEqual(handled, [{ type: 'setConfigOption', configId: 'mode', value: 'team' }]);
});

test('given team while the agent is at single, it sends team; given single it sends single; given on it acts as if nothing was given', async () => {
  const given = async (args) => {
    const { chat, handled } = fakeChat({ configOptions: [engineMode('single')] });
    await chatCommands(chat).setTeamSingle(args);
    return handled;
  };
  assert.deepEqual(await given({ value: 'team' }), [{ type: 'setConfigOption', configId: 'mode', value: 'team' }]);
  assert.deepEqual(await given({ value: 'single' }), [{ type: 'setConfigOption', configId: 'mode', value: 'single' }]);
  assert.deepEqual(await given({ value: 'on' }), [{ type: 'setConfigOption', configId: 'mode', value: 'team' }]);
});

test('an option named mode whose values are not team and single is not the engine option: the command sends nothing and returns without error', async () => {
  const claudeMode = { id: 'mode', type: 'select', currentValue: 'default', options: [{ value: 'default' }, { value: 'plan' }] };
  const { chat, handled } = fakeChat({ configOptions: [claudeMode] });
  await chatCommands(chat).setTeamSingle({});
  assert.deepEqual(handled, []);

  const logged = [];
  await runCommand(chatCommands(chat), { call: (op) => logged.push(op) }, { name: 'setTeamSingle', args: {} });
  assert.deepEqual(logged, []);
  assert.deepEqual(handled, []);
});

test('a session with only an autonomy option sends nothing and returns without error, and runCommand sends the bridge no call', async () => {
  const autonomy = { id: 'autonomy', type: 'select', currentValue: 'off', options: [{ value: 'off' }, { value: 'on' }] };
  const { chat, handled } = fakeChat({ configOptions: [autonomy] });
  await chatCommands(chat).setTeamSingle({});
  assert.deepEqual(handled, []);

  const logged = [];
  await runCommand(chatCommands(chat), { call: (op) => logged.push(op) }, { name: 'setTeamSingle', args: {} });
  assert.deepEqual(logged, []);
  assert.deepEqual(handled, []);
});

test('a session that is null or has no configOptions sends nothing and returns without error, and runCommand sends the bridge no call', async () => {
  for (const session of [null, {}]) {
    const { chat, handled } = fakeChat(session);
    await chatCommands(chat).setTeamSingle({});
    assert.deepEqual(handled, []);

    const logged = [];
    await runCommand(chatCommands(chat), { call: (op) => logged.push(op) }, { name: 'setTeamSingle', args: {} });
    assert.deepEqual(logged, []);
    assert.deepEqual(handled, []);
  }
});

test('setMode still sends its own intent with the given modeId', () => {
  const { chat, handled } = fakeChat({ configOptions: [] });
  chatCommands(chat).setMode({ modeId: 'plan' });
  assert.deepEqual(handled, [{ type: 'setMode', modeId: 'plan' }]);
});
