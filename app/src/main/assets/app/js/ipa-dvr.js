(function (global) {
    "use strict";
    var TV = global.TV, bridge = global.APLAndroid;
    if (!bridge) return;

    var requested = null, relay = "", observer = 0;

    function state() { return JSON.parse(bridge.ipaRecordingState()); }

    function tune(channel, address) {
        var current = TV.osd.current();
        if (TV.osd.isOpen() && current && current.id === channel.id)
            TV.live.playChannel(channel, TV.player.FULL, address);
    }

    function watch(channel) {
        clearInterval(observer);
        observer = setInterval(function () {
            var status = state();
            if (!status.id) {
                clearInterval(observer);
                relay = "";
                if (status.status !== "Idle") TV.toast(status.status, true);
                if (!document.hidden) tune(channel);
                return;
            }
            if (status.id === channel.id && status.relay && status.relay !== relay && !document.hidden) {
                relay = status.relay;
                tune(channel, relay);
            }
        }, 500);
    }

    global.__ipaDvrEvent = function (result) {
        var channel = requested;
        requested = null;
        if (result.action === "started" && channel && result.value === channel.id) {
            TV.player.stop();
            TV.toast(TV.t("Recording started"));
            watch(channel);
        } else {
            TV.toast(TV.t(result.value), true);
            if (result.action === "failedToStart" && channel) tune(channel);
        }
    };

    function item(channel) {
        if (state().id) return { label: TV.t("Stop Recording"), run: function () { bridge.ipaStopRecording(); } };
        return { label: TV.t("Record Channel"), run: function () {
            requested = channel;
            var source = TV.data.sourceOf(channel);
            bridge.ipaRecord(channel.id, channel.raw || channel.name, TV.data.streamUrl(channel), (source && source.ua) || "");
        } };
    }

    function library() {
        var records = JSON.parse(bridge.ipaRecordings());
        if (!records.length) { TV.toast(TV.t("No recordings yet")); return; }
        TV.menu(TV.t("Recordings"), records.map(function (recording) {
            return { label: recording.name + " · " + new Date(recording.startedAt).toLocaleString(TV.locale),
                run: function () { recordingMenu(recording); } };
        }));
    }

    function recordingMenu(recording) {
        var items = [];
        if (recording.playable) items.push({ label: TV.t("Watch"), icon: "play", run: function () {
            if (!TV.ipaDvr.canTune(null)) return;
            var url = bridge.ipaRecordingAddress(recording.id);
            if (!url) { TV.toast(TV.t("Recording folder unavailable"), true); return; }
            TV.osd.close();
            TV.osd.vod({ url: url, title: recording.name, item: { id: recording.id, name: recording.name, kind: "recording" },
                         noResume: true, onClose: library });
        } });
        if (recording.status !== "RECORDING") items.push({ label: TV.t("Delete Recording"), danger: true, run: function () {
            TV.alert({ title: TV.t("Delete Recording"), message: recording.name, buttons: [
                { label: TV.t("Delete"), run: function () {
                    if (!bridge.ipaDeleteRecording(recording.id)) TV.toast(TV.t("Could not delete recording"), true);
                    if (TV.shell && TV.shell.current() === "recordings") recordings.show(); else library();
                } },
                { label: TV.t("Cancel"), run: library }
            ] });
        } });
        if (items.length) TV.menu(recording.name, items);
        else TV.toast(TV.t("Recording in progress"));
    }

    TV.ipaDvr = { state: state, item: item, library: library, canTune: function (channel) {
        var id = state().id;
        if (!id || (channel && channel.id === id)) return true;
        TV.toast(TV.t("Stop the current recording before changing channels."), true);
        return false;
    } };

    var root, list, rows, nav, hint, visible = false;
    function render() {
        if (!root) {
            root = TV.$("v-recordings");
            root.innerHTML = "<div class='rec__title'>" + TV.esc(TV.t("Recordings")) + "</div>" +
                "<div class='rec__hint' id='recHint'></div><div class='rec__list'><div class='rec__rows' id='recRows'></div></div>";
            list = TV.$("recRows"); hint = TV.$("recHint");
        }
        var records = [];
        try { records = JSON.parse(bridge.ipaRecordings() || "[]"); } catch (e) {}
        list.innerHTML = "";
        if (!records.length) {
            list.innerHTML = "<div class='rec__empty'>" + TV.esc(TV.t("No recordings yet. Start one from a live channel.")) + "</div>";
            nav = null; hint.textContent = ""; return;
        }
        var tiles = [];
        records.slice().reverse().forEach(function (recording) {
            var row = document.createElement("div"); row.className = "rec__row";
            row.innerHTML = "<div class='rec__name'>" + TV.esc(recording.name || TV.t("Recording")) + "</div>" +
                "<div class='rec__meta'>" + TV.esc(new Date(recording.startedAt).toLocaleString(TV.locale)) + " · " +
                TV.esc(recording.status === "RECORDING" ? TV.t("Recording now") : recording.playable ? TV.t("Ready to watch") : TV.t("Unavailable")) + "</div>";
            list.appendChild(row); tiles.push(row);
        });
        nav = new TV.Nav({
            onFocus: function (i, tile) { hint.textContent = records.slice().reverse()[i].playable ? TV.t("OK for playback and recording actions") : TV.t("This recording is not ready to play");
                var y = tile.offsetTop - 170; list.style.transform = "translateY(" + (-Math.max(0, y)) + "px)"; },
            onSelect: function (i) { recordingMenu(records.slice().reverse()[i]); }
        });
        nav.setTiles(tiles, 0);
        if (!visible || TV.shell.focusOn() !== "view") nav.blur();
    }
    var recordings = {
        show: function () { visible = true; TV.bg("", "dark"); render(); },
        hide: function () { visible = false; },
        enter: function () { if (nav) nav.refocus(); },
        blur: function () { if (nav) nav.blur(); },
        tap: function (target) { if (!nav) return false; var i = nav.tiles.findIndex(function (tile) { return tile.contains(target); }); if (i < 0) return false; nav.focus(i); nav.ok(); return true; },
        key: function (code) { if (!nav) return code !== TV.KEY.UP; return nav.key(code); },
        ok: function () { if (nav) nav.ok(); }
    };
    TV.views = TV.views || {}; TV.views.recordings = recordings;
})(window);
