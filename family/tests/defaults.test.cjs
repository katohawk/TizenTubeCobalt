const test = require('node:test');
const assert = require('node:assert/strict');
const {readFileSync} = require('node:fs');
const vm = require('node:vm');
const code = readFileSync(__dirname + '/../assets/abc/defaults.js', 'utf8');
const setup = new vm.Script(code);

function page() {
    const values = new Map();
    const calls = [];
    const localStorage = {
        getItem: key => values.get(key) ?? null,
        setItem: (key, value) => values.set(key, value),
    };
    const timers = new Map();
    const listeners = new Map();
    const events = {
        addEventListener: (name, fn) => listeners.set(name, fn),
        removeEventListener: (name, fn) => { if (listeners.get(name) === fn) listeners.delete(name); },
    };
    const player = {
        ...events,
        enabled: false,
        changes: 0,
        isSubtitlesOn() { return this.enabled; },
        toggleSubtitlesOn() { this.enabled = true; this.changes++; },
        getPlayerState: () => 1,
    };
    const context = {
        setInterval: fn => { timers.set(fn, fn); return fn; },
        clearInterval: fn => timers.delete(fn),
        document: {...events, querySelector: selector => selector === 'video' || player},
        window: {...events, _yttv: {app: {instance: {resolveCommand: command => calls.push(command)}}}},
        location: {origin: 'https://www.youtube.com', pathname: '/tv', hash: '#/watch?v=first&list=songs'},
        localStorage,
        URLSearchParams,
    };
    return {
        values, calls, context, player, listeners,
        tick() {
            const active = [...timers.values()];

            active.forEach(fn => fn());
        },
        run: () => setup.runInNewContext(context),
    };
}

test('settings are scoped to YouTube TV', () => {
    const p = page();
    p.context.location.pathname = '/watch';
    assert.equal(p.run(), false);
    p.context.location = {origin: 'https://example.org', pathname: '/tv'};
    assert.equal(p.run(), false);
    assert.equal(p.values.size, 0);
    assert.equal(p.calls.length, 0);
});

test('first use, delayed readiness, and later user choices', () => {
    const p = page();
    const app = p.context.window._yttv.app;
    delete p.context.window._yttv.app;
    assert.equal(p.run(), false);
    p.context.window._yttv.app = app;
    assert.equal(p.run(), true);
    const config = JSON.parse(p.values.get('ytaf-configuration'));
    assert.equal(config.showWelcomeToast, false);
    assert.equal(config.enablePreviews, false);
    assert.equal(config.reloadHomeOnStartup, false);
    assert.equal(config.enableWhoIsWatchingMenu, false);
    assert.equal(p.calls.length, 1);
    assert.equal(p.calls[0].setClientSettingEndpoint.settingDatas[0].boolValue, false);
    p.values.set('ytaf-configuration', '{"enablePreviews":true}');
    assert.equal(p.run(), true);
    assert.equal(p.calls.length, 1);
    assert.equal(JSON.parse(p.values.get('ytaf-configuration')).enablePreviews, true);
});

test('apply CC again on next episode but leave a manual change alone on the same episode', () => {
    const p = page();
    p.run();
    p.tick();
    p.tick();
    p.tick();
    assert.equal(p.player.enabled, true);
    p.player.enabled = false;
    p.tick();
    assert.equal(p.player.enabled, false);
    p.context.location.hash = '#/watch?v=second&list=songs';
    p.tick();
    p.tick();
    assert.equal(p.player.enabled, true);
    assert.equal(p.player.changes, 2);
});

test('do not turn captions on in a preview or while buffering', () => {
    const p = page();
    p.context.location.hash = '#/';
    p.run();
    p.tick();
    assert.equal(p.player.changes, 0);
    p.context.location.hash = '#/watch?v=third';
    p.player.getPlayerState = () => 3;
    p.tick();
    assert.equal(p.player.changes, 0);
    p.player.getPlayerState = () => 1;
    p.tick();
    p.tick();
    assert.equal(p.player.changes, 1);
});


test('the native global switch cancels a pending request and can be turned back on', () => {
    const p = page();
    p.run();
    p.tick();
    new vm.Script(code.replace('/*AUTO_CC*/true', 'false')).runInNewContext(p.context);
    p.tick();
    p.tick();
    assert.equal(p.player.changes, 0);
    p.run();
    p.tick();
    p.tick();
    assert.equal(p.player.changes, 1);
});
