/**
 * inject.js - Score Bridge for Punch Box Game (Construct 3)
 * 
 * This script runs inside the game's iframe and communicates
 * score data to the parent Next.js application via postMessage.
 * 
 * Messages sent to parent:
 *   { type: "GAME_SCORE_UPDATE", score, starScore, highScore }
 *   { type: "GAME_OVER", score, starScore, highScore, isNewHighScore }
 *   { type: "GAME_STARTED" }
 *   { type: "GAME_READY" }
 */
(function () {
    "use strict";

    // --------------------------------------------------------------------------
    // HARD CSS OVERRIDE: Prevent HTML Game Menu from ever rendering visually!
    // The canvas is permanently stripped of entirely visibility down to the CSS
    // rendering engine itself, UNTIL the game layout successfully begins.
    // --------------------------------------------------------------------------
    try {
        var style = document.createElement('style');
        style.innerHTML = "\
            canvas { \
                opacity: 0 !important; \
                visibility: hidden !important; \
                transition: none !important; \
            } \
            canvas.is-playing { \
                opacity: 1 !important; \
                visibility: visible !important; \
            } \
        ";
        document.head.appendChild(style);
    } catch(e) { console.error("CSS Inject Failed", e); }

    // --------------------------------------------------------------------------
    // Disable Web Workers natively in Construct 3

    /* try {
        delete window.OffscreenCanvas;
        window.OffscreenCanvas = undefined;
    } catch (e) {} */

    var POLL_INTERVAL = 300; // ms between polls
    var pollTimer = null;

    // State tracking
    var lastScore = -1;
    var lastHighScore = -1;
    var wasInGameLayout = false;
    var gameOverSent = false;
    var gameReadySent = false;
    var polyfillScore = 0; // Store score from MainJavaClass.myScore
    var pendingStartLayout = false; // Flag to jump to "Game" layout when ready

    // ─── Polyfills ────────────────────────────────────────────

    /**
     * Mobile games often use different object names for their native bridges.
     * We stub all common ones to capture the score.
     */
    function setupPolyfills() {
        var bridgeNames = ["MainJavaClass", "Android", "GameInterface", "C3Bridge", "JSInterface"];
        bridgeNames.forEach(function (name) {
            if (typeof window[name] === "undefined") {
                window[name] = {
                    myScore: function (s) { handleNativeScore(s, name); },
                    setScore: function (s) { handleNativeScore(s, name); },
                    submitScore: function (s) { handleNativeScore(s, name); },
                    gameReady: function () { console.log("[inject.js] " + name + ".gameReady"); },
                    gameOver: function () { console.log("[inject.js] " + name + ".gameOver"); }
                };
            } else if (window[name] && !window[name].antigravityInjected) {
                // Wrap existing methods if they exist
                var original = window[name].myScore;
                window[name].myScore = function (s) {
                    handleNativeScore(s, name);
                    if (typeof original === "function") original(s);
                };
                window[name].antigravityInjected = true;
            }
        });
    }

    function handleNativeScore(score, bridge) {
        console.log("[inject.js] Native call via " + bridge + ":", score);
        var s = Number(score);
        if (!isNaN(s)) {
            polyfillScore = Math.max(polyfillScore, s);
            poll();
        }
    }

    // ─── Runtime Access ───────────────────────────────────────

    function getRuntime() {
        if (typeof window.C3_GetRuntime === "function") {
            try { return window.C3_GetRuntime(); } catch (e) { }
        }

        // Check for common interface locations
        var candidates = [
            window["c3_runtimeInterface"],
            window["runtimeInterface"],
            window["cr_runtimeInterface"]
        ];

        for (var i = 0; i < candidates.length; i++) {
            var c = candidates[i];
            if (c && typeof c._GetLocalRuntime === "function") {
                try {
                    var rt = c._GetLocalRuntime();
                    if (rt) return rt;
                } catch (e) { }
            }
        }

        return window["c3runtime"] || window["cr_runtime"] || window["runtime"] || null;
    }

    // ─── Read Score from SpriteFont/Text ──────────────────────

    function getObjectText(rt, typeName) {
        try {
            var r = rt.runtime || rt._iRuntime || rt;

            // 1. Try modern C3 runtime object access
            if (r.objects && r.objects[typeName]) {
                var inst = r.objects[typeName].getFirstInstance();
                if (inst) return inst.text || inst.ma || "";
            }

            // 2. Try iterating all types (robust for varied internal names)
            var types = r.types || r.ka || r.oa || (r.objects);
            if (types) {
                for (var key in types) {
                    var t = types[key];
                    if (t && typeof t.getName === "function" && t.getName().toLowerCase() === typeName.toLowerCase()) {
                        var inst = t.getFirstInstance ? t.getFirstInstance() : (t.instances ? t.instances[0] : null);
                        if (inst) return inst.text || inst.ma || "";
                    }
                    if (t && t.name && t.name.toLowerCase() === typeName.toLowerCase()) {
                        var inst = t.instances ? t.instances[0] : null;
                        if (inst) return inst.text || inst.ma || "";
                    }
                }
            }
        } catch (e) { }
        return "";
    }

    function getObjectNumber(rt, typeName) {
        var text = getObjectText(rt, typeName);
        if (!text) return null;
        // Extract first numeric part (e.g. "Score: 120" -> "120")
        var match = text.match(/\d+/);
        return match ? parseInt(match[0], 10) : 0;
    }

    // ─── Variable Search ──────────────────────────────────────

    function findVarValue(rt, name) {
        if (!rt) return null;
        var searchName = name.toLowerCase();
        var r = rt.runtime || rt._iRuntime || rt;

        // 1. Try standard accessors by Name
        if (typeof r.GetGlobalVariableValueByName === "function") {
            try { var val = r.GetGlobalVariableValueByName(name); if (val !== undefined && val !== null) return val; } catch (e) { }
        }

        // 2. Index-based lookup (e.g. Penalty uses Score=48, HighScore=59, Punch Box may vary)
        if (typeof r.getGlobalVariableValue === "function") {
            try {
                if (searchName === "score") { var s = r.getGlobalVariableValue(48); if (s !== undefined) return s; }
                if (searchName === "highscore") { var h = r.getGlobalVariableValue(59); if (h !== undefined) return h; }
            } catch (e) { }
        }

        // 3. Deep container scanning
        var containers = [
            r.vars, r.globalVars, r.all_global_vars, r._globalVars,
            r.globalVarValues, r._globalVarValues, r.ba, r.ka, r.oa
        ];

        for (var i = 0; i < containers.length; i++) {
            var c = containers[i];
            if (!c) continue;

            if (Array.isArray(c)) {
                for (var k = 0; k < c.length; k++) {
                    var v = c[k];
                    if (v && v.name && v.name.toLowerCase() === searchName) {
                        return (v.data !== undefined) ? v.data : v.value;
                    }
                    // Some C3 versions use simple arrays
                    if (searchName === "score" && k === 48 && typeof v === "number") return v;
                    if (searchName === "highscore" && k === 59 && typeof v === "number") return v;
                }
            } else {
                for (var key in c) {
                    if (key.toLowerCase() === searchName) {
                        var val = c[key];
                        if (typeof val === "number" || typeof val === "string") return val;
                        if (val && val.value !== undefined) return val.value;
                        if (val && typeof val.getValue === "function") return val.getValue();
                    }
                }
            }
        }
        return null;
    }

    // ─── Layout Detection ─────────────────────────────────────

    function getCurrentLayout(rt) {
        try {
            var r = rt.runtime || rt._iRuntime || rt;
            var layoutObj = r.running_layout || r.layout || r._runningLayout || r.ca || r.oa;
            if (layoutObj && layoutObj.name) return layoutObj.name;
            if (typeof r.GetRunningLayout === "function") return r.GetRunningLayout().name;
        } catch (e) { }
        return "";
    }

    // ─── Message Sending ──────────────────────────────────────

    function sendToParent(msg) {
        if (msg.type === "GAME_SCORE_UPDATE" || msg.type === "GAME_OVER") {
            console.log("[inject.js] Post -> ", msg.type, "score:", msg.score);
        }
        try {
            if (window.parent && window.parent !== window) {
                window.parent.postMessage(msg, "*");
            }
        } catch (e) { }
        try {
            window.dispatchEvent(new CustomEvent("gameMessage", { detail: msg }));
        } catch (e) { }
        try {
            if (window.Android) {
                if (msg.type === "GAME_SCORE_UPDATE" && window.Android.onScoreUpdate) {
                    window.Android.onScoreUpdate(msg.score || 0);
                } else if (msg.type === "GAME_OVER" && window.Android.onGameOver) {
                    window.Android.onGameOver(msg.score || 0);
                } else if (msg.type === "GAME_READY" && window.Android.onRuntimeReady) {
                    window.Android.onRuntimeReady();
                } else if (msg.type === "GAME_STARTED" && window.Android.onGameStarted) {
                    // Signal Android to reveal the WebView — game layout is now active
                    window.Android.onGameStarted();
                }
            }
        } catch(e) { console.error("Android Bridge Error: ", e); }
    }

    // ─── Main Poll Loop ───────────────────────────────────────

    function poll() {
        var rt = getRuntime();
        if (!rt) return;

        if (!gameReadySent) {
            gameReadySent = true;
            console.log("[inject.js] Bridge ready. Monitoring variables...");
            sendToParent({ type: "GAME_READY" });
        }

        var layout = getCurrentLayout(rt);
        var isInGame = false;
        if (layout) {
            var lowLayout = layout.toLowerCase();
            isInGame = (lowLayout.indexOf("game") !== -1 || (lowLayout.indexOf("main") === -1 && lowLayout.indexOf("menu") === -1 && lowLayout.indexOf("splash") === -1));
        }

        // Auto-Jump to Game Layout if pending and we are currently on Menu/Splash
        if (pendingStartLayout && !isInGame && layout) {
             var lowLayout = layout.toLowerCase();
             if (lowLayout.indexOf("menu") !== -1 || lowLayout.indexOf("splash") !== -1) {
                console.log("[inject.js] Auto-jumping to Game layout...");
                window._androidStartGame();
             }
        }

        // Read scores
        var vScore = findVarValue(rt, "Score");
        var vHighScore = findVarValue(rt, "HighScore");
        var oScore = getObjectNumber(rt, "txtScore");
        var oHighScore = getObjectNumber(rt, "txtHighScore");

        var score = Math.max(Number(polyfillScore) || 0, Number(vScore) || 0, Number(oScore) || 0);
        var highScore = Math.max(Number(vHighScore) || 0, Number(oHighScore) || 0);

        // Game Start detection
        if (isInGame && !wasInGameLayout) {
            console.log("[inject.js] Start detected (" + layout + ")");
            
            // Restore canvas visibility for the new game using our strict CSS override
            var canvas = document.querySelector("canvas");
            if (canvas) { 
                canvas.classList.add("is-playing");
                canvas.style.opacity = "1"; canvas.style.visibility = "visible"; 
            }
            
            gameOverSent = false;
            pendingStartLayout = false; // Reset jump flag
            lastScore = 0;
            polyfillScore = 0;
            sendToParent({ type: "GAME_STARTED" });
        }

        // Aggressively hide game's internal score and home UI on every tick
        // using requestAnimationFrame for 60fps hiding, pushing objects off-screen instantly
        if (isInGame) {
            window._isHidingHooked = true;
            if (!window._hideLoopRunning) {
                window._hideLoopRunning = true;
                function loopHide() {
                    if (window._isHidingHooked) {
                        hideGameHomeButton(rt);
                        
                        // Ultra-fast 60FPS detection of Game Over layout switch.
                        // Stops the HTML Menu frame from drawing on the screen even for a split second.
                        var currentLayoutFast = getCurrentLayout(rt);
                        if (currentLayoutFast) {
                            var lLow = currentLayoutFast.toLowerCase();
                            if ((lLow.indexOf("menu") !== -1 || lLow.indexOf("splash") !== -1) && !gameOverSent) {
                                // Instantly yank the strictly visible state out of the game's HTML
                                var canvas = document.querySelector("canvas");
                                if (canvas) { 
                                    canvas.classList.remove("is-playing");
                                    canvas.style.opacity = "0"; canvas.style.visibility = "hidden"; 
                                }
                                gameOverSent = true;
                                window._isHidingHooked = false; // Stop hooking
                                
                                var finalScore = getObjectNumber(rt, "txtScore") || findVarValue(rt, "Score") || 0;
                                var bestScore = findVarValue(rt, "HighScore") || getObjectNumber(rt, "txtHighScore") || 0;
                                sendToParent({
                                    type: "GAME_OVER",
                                    score: finalScore,
                                    starScore: 0,
                                    highScore: bestScore,
                                    isNewHighScore: finalScore >= bestScore && finalScore > 0
                                });
                            }
                        }
                        
                        requestAnimationFrame(loopHide);
                    } else {
                        window._hideLoopRunning = false;
                    }
                }
                requestAnimationFrame(loopHide);
            }
        } else {
            window._isHidingHooked = false;
        }

        // Score update detection
        if (!gameOverSent && (score > 0 || isInGame)) {
            if (score !== lastScore || highScore !== lastHighScore) {
                lastScore = score;
                lastHighScore = highScore;
                sendToParent({
                    type: "GAME_SCORE_UPDATE",
                    score: score,
                    starScore: 0,
                    highScore: highScore
                });
            }
        }

        // Game Over detection
        if (!isInGame && wasInGameLayout && !gameOverSent) {
            console.log("[inject.js] Over detected. Final Score:", score);
            
            // Instantly blank out the canvas via CSS engine so the user never sees the HTML layout
            var canvas = document.querySelector("canvas");
            if (canvas) { 
                canvas.classList.remove("is-playing");
                canvas.style.opacity = "0"; canvas.style.visibility = "hidden"; 
            }
            
            gameOverSent = true;
            sendToParent({
                type: "GAME_OVER",
                score: score,
                starScore: 0,
                highScore: highScore,
                isNewHighScore: score >= highScore && score > 0
            });
        }

        wasInGameLayout = isInGame;
    }

    // ─── Initialization ───────────────────────────────────────

    function init() {
        setupPolyfills();
        var waitTimer = setInterval(function () {
            if (getRuntime()) {
                clearInterval(waitTimer);
                console.log("[inject.js] Runtime found. Starting Punch Box score bridge...");
                pollTimer = setInterval(poll, POLL_INTERVAL);
                poll();
            }
        }, 200);
    }

    if (document.readyState === "loading") {
        document.addEventListener("DOMContentLoaded", init);
    } else {
        init();
    }

    // ─── Aliases and Stubs (for Monster RUN compatibility) ────
    function getEventVar(rt, name) { return findVarValue(rt, name); }
    function getSpriteFontNumber(rt, name) { return getObjectNumber(rt, name); }
    function isPlayerDead(rt) { return false; } // Stub for Punch Box game

    // ─── Public API (for debugging in console) ────────────────
    window.__gameScoreBridge = {
        getScores: function () {
            var rt = getRuntime();
            if (!rt) return { error: "Runtime not found" };
            return {
                score: getEventVar(rt, "score") || getSpriteFontNumber(rt, "txtScore") || polyfillScore,
                highScore: getEventVar(rt, "HighScore") || getSpriteFontNumber(rt, "txtHighScore"),
                starScore: getEventVar(rt, "starScore") || 0,
                layout: getCurrentLayout(rt),
                playerDead: isPlayerDead(rt)
            };
        },
        stop: function () {
            if (pollTimer) clearInterval(pollTimer);
        }
    };

    // ─── Native Control API ──────────────────────────────────

    /**
     * Gets the Construct 3 local runtime directly.
     * This game uses non-worker mode (enableWorker=false in main.js),
     * so the runtime is accessible synchronously on the main thread.
     */
    function getLocalRuntime() {
        try {
            // Primary: non-worker mode path (confirmed from main.js)
            if (window.c3_runtimeInterface && window.c3_runtimeInterface._localRuntime) {
                return window.c3_runtimeInterface._localRuntime;
            }
            // Fallback: older Construct
            var rt = getRuntime();
            if (rt) return rt.runtime || rt._iRuntime || rt;
        } catch(e) {}
        return null;
    }

    /**
     * Navigates to the "Game" layout directly using the confirmed C3 runtime.
     * Layout names confirmed from data.json: "Game", "Menu", "Splash".
     */
    window._androidStartGame = function() {
        console.log("[inject.js] _androidStartGame called");
        pendingStartLayout = true;

        var localRt = getLocalRuntime();
        if (localRt) {
            // Method A: goToLayout with confirmed name "Game"
            try {
                if (typeof localRt.goToLayout === "function") {
                    localRt.goToLayout("Game");
                    console.log("[inject.js] goToLayout('Game') called on localRuntime");
                    return;
                }
            } catch(e) { console.warn("[inject.js] goToLayout failed:", e); }

            // Method B: find layout by name in the layout manager
            try {
                var lm = (typeof localRt.getLayoutManager === "function") ? localRt.getLayoutManager()
                        : (localRt._layoutManager || localRt.layoutManager || localRt.ca);
                if (lm) {
                    var gameLayout = null;
                    if (typeof lm.getLayoutByName === "function") {
                        gameLayout = lm.getLayoutByName("Game");
                    } else {
                        // Iterate the layout map
                        var allLayouts = typeof lm.getAllLayouts === "function" ? lm.getAllLayouts()
                                        : (lm._layouts || lm.layouts || []);
                        if (!Array.isArray(allLayouts)) allLayouts = Object.values(allLayouts);
                        for (var i = 0; i < allLayouts.length; i++) {
                            var l = allLayouts[i];
                            var n = typeof l.getName === "function" ? l.getName() : (l.name || l._name || "");
                            if (n === "Game") { gameLayout = l; break; }
                        }
                    }
                    if (gameLayout) {
                        var goFn = localRt.goToLayout || localRt.GoToLayout;
                        if (typeof goFn === "function") {
                            goFn.call(localRt, gameLayout);
                            console.log("[inject.js] goToLayout via layout manager called");
                            return;
                        }
                    }
                }
            } catch(e) { console.warn("[inject.js] layout manager approach failed:", e); }

            // Method C: scan all keys of localRt for a "go to layout" style function
            try {
                for (var key in localRt) {
                    if ((key === "goToLayout" || key === "GoToLayout" || key === "changeLayout") &&
                            typeof localRt[key] === "function") {
                        localRt[key]("Game");
                        console.log("[inject.js] layout change via key '" + key + "'");
                        return;
                    }
                }
            } catch(e) {}
        }

        // Method D: Reliable fallback — simulate a canvas touch at the PLAY button position.
        // From data.json: Play object is on the "BG" layer of the "Menu" layout,
        // positioned at approximately (384.5, 798) in a 768×1366 canvas.
        // 798/1366 ≈ 0.584 from top.  We also try neighbouring Y values.
        simulateCanvasPlayClick();
    };

    /**
     * Hides the in-game "Home" button and game's own score UI.
     * Confirmed from data.json: the objects are named exactly "Home", "SpriteFont", "BEST", "Timer_Box", "Volume"
     * We constantly hide them to ensure your native Android score logic is strictly used.
     */
    function hideGameHomeButton(rt) {
        try {
            var localRt = getLocalRuntime();
            if (!localRt) return;

            var targetNames = ["Home", "SpriteFont", "BEST", "Timer_Box", "Volume"];
            var targetTypes = [];

            // Scan objectTypes map for any of our target names
            var objs = localRt._objectTypes || localRt.objectTypes || localRt.objects || {};
            if (objs.forEach) {
                objs.forEach(function(ot) {
                    var n = typeof ot.getName === "function" ? ot.getName() : (ot.name || ot._name || "");
                    if (targetNames.indexOf(n) !== -1) targetTypes.push(ot);
                });
            } else {
                for (var k in objs) {
                    var ot = objs[k];
                    var n = typeof ot.getName === "function" ? ot.getName() : (ot.name || ot._name || k);
                    if (targetNames.indexOf(n) !== -1) targetTypes.push(ot);
                }
            }

            targetTypes.forEach(function(ot) {
                var insts = typeof ot.getAllInstances === "function" ? ot.getAllInstances()
                          : (ot.instances || ot._instances || []);
                if (!Array.isArray(insts)) insts = Array.from(insts);
                insts.forEach(function(inst) {
                    try {
                        if (typeof inst.setVisible  === "function") inst.setVisible(false);
                        if (typeof inst.setOpacity  === "function") inst.setOpacity(0);
                        if (typeof inst.setX        === "function") inst.setX(-99999);
                        if (typeof inst.setY        === "function") inst.setY(-99999);
                        if ("visible"   in inst) inst.visible   = false;
                        if ("opacity"   in inst) inst.opacity   = 0;
                        if ("isVisible" in inst) inst.isVisible = false;
                        if ("x"         in inst) inst.x         = -99999;
                        if ("y"         in inst) inst.y         = -99999;
                    } catch(e) {}
                });
            });

            // Also hide the "HUD" layer entirely — confirmed layer name from data.json
            try {
                var layout = localRt._runningLayout || localRt.runningLayout || localRt.layout ||
                             (localRt.getRunningLayout && localRt.getRunningLayout());
                if (layout) {
                    var layers = layout.layers || layout._layers;
                    if (layers) {
                        var layerArr = Array.isArray(layers) ? layers : Array.from(layers);
                        layerArr.forEach(function(layer) {
                            try {
                                var ln = typeof layer.getName === "function" ? layer.getName()
                                        : (layer.name || layer._name || "");
                                // Only hide the HUD layer (it has Home button + score overlay)
                                if (ln === "HUD") {
                                    if (typeof layer.setVisible === "function") layer.setVisible(false);
                                    else { layer.visible = false; }
                                    console.log("[inject.js] HUD layer hidden");
                                }
                            } catch(e) {}
                        });
                    }
                }
            } catch(e) { console.warn("[inject.js] layer hide failed:", e); }

        } catch(e) { console.warn("[inject.js] hideGameHomeButton error:", e); }
    }

    /**
     * Fires a pointer/touch tap on the game canvas at the PLAY button position.
     * EXACT position from data.json: Play object at (384.5, 798) in a 768×1366 canvas.
     * 798/1366 = 0.584 from top. We stagger 4 nearby Y values for touch accuracy.
     */
    function simulateCanvasPlayClick() {
        var canvas = document.querySelector("canvas");
        if (!canvas) { console.warn("[inject.js] simulateCanvasPlayClick: no canvas"); return; }
        var rect = canvas.getBoundingClientRect();
        var cx   = rect.left + rect.width * 0.5;
        // EXACT Y from data.json: 798/1366 ≈ 0.584. Also try nearby values for different screen sizes.
        var yRatios = [0.55, 0.58, 0.60, 0.62];

        yRatios.forEach(function(ratio, i) {
            var cy = rect.top + rect.height * ratio;
            var baseDelay = i * 250; // stagger: 0ms, 250ms, 500ms, 750ms

            // ── TouchEvent approach (what Construct 3 mobile games primarily use)
            setTimeout(function() {
                try {
                    var touch = new Touch({
                        identifier: i + 1,
                        target: canvas,
                        clientX: cx, clientY: cy,
                        pageX:   cx, pageY:   cy,
                        screenX: cx, screenY: cy,
                        radiusX: 1, radiusY: 1, rotationAngle: 0, force: 1
                    });
                    var tList = document.createTouchList ? document.createTouchList(touch) : [touch];
                    [canvas, window].forEach(function(t) {
                        t.dispatchEvent(new TouchEvent("touchstart", {
                            bubbles: true, cancelable: true,
                            touches: tList, targetTouches: tList, changedTouches: tList
                        }));
                    });
                    setTimeout(function() {
                        var empty = document.createTouchList ? document.createTouchList() : [];
                        [canvas, window].forEach(function(t) {
                            t.dispatchEvent(new TouchEvent("touchend", {
                                bubbles: true, cancelable: true,
                                touches: empty, targetTouches: empty, changedTouches: tList
                            }));
                        });
                    }, 80);
                    console.log("[inject.js] TouchEvent tap at y=" + ratio + " (" + Math.round(cy) + ")");
                } catch(e) {
                    // ── PointerEvent fallback (desktop / some Android WebViews)
                    try {
                        [canvas, window].forEach(function(t) {
                            t.dispatchEvent(new PointerEvent("pointerdown", {
                                bubbles: true, cancelable: true,
                                clientX: cx, clientY: cy, pointerId: 1, isPrimary: true
                            }));
                        });
                        setTimeout(function() {
                            [canvas, window].forEach(function(t) {
                                t.dispatchEvent(new PointerEvent("pointerup", {
                                    bubbles: true, cancelable: true,
                                    clientX: cx, clientY: cy, pointerId: 1, isPrimary: true
                                }));
                            });
                        }, 80);
                        console.log("[inject.js] PointerEvent tap at y=" + ratio);
                    } catch(e2) { console.warn("[inject.js] tap failed:", e2); }
                }
            }, baseDelay);
        });
    }

    /**
     * Best-effort: hide Construct 3 objects that look like a home / back button.
     * Called 400ms after the game layout is detected to let objects initialise.
     */
    function hideGameHomeButton(rt) {
        try {
            var r = rt.runtime || rt._iRuntime || rt;
            if (!r || !r.objects) return;

            // Names commonly used for a home / back button in Construct 3 games
            var candidates = [
                "Home", "home", "HomeBtn", "homeBtn", "BtnHome", "btnHome",
                "Back", "back", "BackBtn", "backBtn", "BtnBack", "btnBack",
                "Menu", "menu", "MenuBtn", "menuBtn", "BtnMenu", "btnMenu",
                "ButtonHome", "buttonHome", "ButtonBack", "buttonBack"
            ];

            candidates.forEach(function(name) {
                if (!r.objects[name]) return;
                try {
                    var type = r.objects[name];
                    var insts = [];
                    if (typeof type.getAllInstances === "function") insts = type.getAllInstances();
                    else if (Array.isArray(type.instances))        insts = type.instances;
                    else if (typeof type.getFirstInstance === "function") {
                        var f = type.getFirstInstance(); if (f) insts = [f];
                    }
                    insts.forEach(function(inst) {
                        try {
                            if (typeof inst.setVisible  === "function") inst.setVisible(false);
                            if (typeof inst.setOpacity  === "function") inst.setOpacity(0);
                            if ("isVisible" in inst) inst.isVisible = false;
                            if ("visible"   in inst) inst.visible   = false;
                            if ("opacity"   in inst) inst.opacity   = 0;
                            console.log("[inject.js] Hidden: " + name);
                        } catch(e) {}
                    });
                } catch(e) {}
            });

            // Also try hiding a layer that only contains the home button (named "HUD", "UI", etc.)
            var layout = r.running_layout || r.layout || r._runningLayout;
            if (layout && layout.layers) {
                layout.layers.forEach(function(layer) {
                    try {
                        var lname = (typeof layer.getName === "function" ? layer.getName() : layer.name || "").toLowerCase();
                        // Only hide layers explicitly named as a simple UI/button layer
                        if (lname === "buttons" || lname === "homebutton" || lname === "home_btn") {
                            if (typeof layer.setVisible === "function") layer.setVisible(false);
                            else layer.visible = false;
                            console.log("[inject.js] Hidden layer: " + lname);
                        }
                    } catch(e) {}
                });
            }
        } catch(e) { console.warn("[inject.js] hideGameHomeButton error:", e); }
    }

    /**
     * Controls the game's master volume.
     * @param {boolean} enabled 
     */
    window._androidSetSound = function(enabled) {
        console.log("[inject.js] _androidSetSound:", enabled);
        var rt = getRuntime();
        if (!rt) return;

        try {
            var r = rt.runtime || rt._iRuntime || rt;
            var vol = enabled ? 1 : 0;
            
            // 1. Try standard audio runtime access
            if (r.audio) {
                if (typeof r.audio.setMasterVolume === "function") {
                    r.audio.setMasterVolume(vol);
                }
            }
            
            // 2. Try window.cr legacy access
            if (window.cr && cr.plugins_.Audio) {
                // This will be caught by the hijack if setup, or we can call it here
            }
        } catch (e) {
            console.error("[inject.js] Failed to set sound state:", e);
        }
    };

})();
