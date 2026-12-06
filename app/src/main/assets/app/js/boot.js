/* Load the APL TV UI bundled in the signed Personal IPTV APK. */
(function (global) {
    "use strict";
    var scripts = global.TV_BUILD.scripts;
    var index = 0;
    (function next() {
        if (index >= scripts.length) return;
        var script = document.createElement("script");
        script.src = scripts[index++];
        script.onload = next;
        script.onerror = function () {
            document.getElementById("bootMsg").textContent = "Could not load Personal IPTV.";
        };
        document.body.appendChild(script);
    })();
})(window);
