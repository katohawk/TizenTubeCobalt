// Run on YouTube's TV page only. These are first-use defaults, not recurring overrides.
(() => {
    if (location.origin !== 'https://www.youtube.com' || location.pathname !== '/tv') return false;
    try {
        const version = 'family-tv.defaults.v1';
        const prefsKey = 'ytaf-configuration';
        if (!localStorage.getItem(version)) {
            const prefs = JSON.parse(localStorage.getItem(prefsKey) || '{}');
            Object.assign(prefs, {
                enablePreviews: false,
                showWelcomeToast: false,
                enableUpdater: false,
                enableWhoIsWatchingMenu: false,
                permanentlyEnableWhoIsWatchingMenu: false,
                enableWhosWatchingMenuOnAppExit: false,
                reloadHomeOnStartup: false,
            });
            localStorage.setItem(prefsKey, JSON.stringify(prefs));
            localStorage.setItem(version, '1');
        }
        // Navigation can replace the player without a reload or a hashchange event.
        // The app-wide switch controls automatic activation, not manual CC or its language.
        const autoCC = /*AUTO_CC*/true;
        if (!autoCC && window.familyCaptionTimer) {
            clearInterval(window.familyCaptionTimer);
            delete window.familyCaptionTimer;
        }
        if (autoCC && !window.familyCaptionTimer) {
            let episode;
            let attempts = 0;
            let done = false;
            const check = () => {
                if (document.hidden || !location.hash.includes('/watch')) return;
                const id = new URLSearchParams(location.hash.split('?')[1]).get('v');
                if (!id || (episode === id && done)) return;
                const player = document.querySelector('.html5-video-player');
                if (player?.getPlayerState?.() !== 1) return;
                if (id !== episode) {
                    // Let the previous track detach before reading the new episode's CC state.
                    episode = id;
                    attempts = 0;
                    done = false;
                    return;
                }
                if (player.isSubtitlesOn?.() || ++attempts > 12) {
                    done = true;
                    return;
                }
                if (typeof player.toggleSubtitlesOn === 'function') player.toggleSubtitlesOn(true);
                else if (player.isSubtitlesOn?.() === false) player.toggleSubtitles?.(true);
            };
            window.familyCaptionTimer = setInterval(check, 900);
        }
        if (!localStorage.getItem('family-tv.preview.v1')) {
            const app = Object.values(window._yttv || {}).find(o => o?.instance?.resolveCommand)?.instance;
            if (!app || !document.querySelector('video')) return false;
            app.resolveCommand({setClientSettingEndpoint: {settingDatas: [
                {clientSettingEnum:{item:'ENABLE_PREVIEWS_WITH_SOUND'}, boolValue:false}
            ]}});
            localStorage.setItem('family-tv.preview.v1','1');
        }
        return true;
    } catch (_) {
        return false;
    }
})()
