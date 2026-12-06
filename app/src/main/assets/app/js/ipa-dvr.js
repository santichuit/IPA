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
                    library();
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
})(window);
