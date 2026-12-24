package view

import BoardGeometry

/**
 * The game screen and what is shared by all screens: page, focus, icons, header, messages and play styles.
 * Which layout applies, and every size that depends on the window, is decided in GameLayout.kt.
 */
internal val GAME_STYLES = """
    html, body { height: 100%; overflow: hidden; }
    body { font-family: 'Inter', -apple-system, BlinkMacSystemFont, 'Segoe UI', sans-serif; background: var(--gradient-bg); color: rgb(var(--colour-text-primary)); }
    button { font-family: inherit; }
    #app { height: 100vh; height: 100dvh; }

    :focus-visible { outline: 3px solid rgb(var(--colour-focus)); outline-offset: 2px; }
    [tabindex="-1"]:focus:not(.cell) { outline: none; }
    .visually-hidden { position: absolute; width: 1px; height: 1px; margin: -1px; overflow: hidden; clip-path: inset(50%); white-space: nowrap; }
    .icon { display: inline-flex; flex-shrink: 0; }
    .icon svg { width: 1.25em; height: 1.25em; fill: none; stroke: currentColor; stroke-width: 2; stroke-linecap: round; stroke-linejoin: round; }

    /* ---- Layout: stacked, stacked with hints beside, or board and panel side by side (.side) ---- */
    .game-wrapper {
        height: 100%; overflow: hidden auto; scrollbar-gutter: auto;
        padding: env(safe-area-inset-top) env(safe-area-inset-right) env(safe-area-inset-bottom) env(safe-area-inset-left);
    }
    .game {
        --u: calc(var(--board-size) / ${BoardGeometry.SIZE});
        min-height: 100%; padding: 6px 10px 10px;
        display: grid; justify-content: center; align-content: start; row-gap: 8px; column-gap: 20px;
        grid-template-columns: var(--panel-size);
        grid-template-areas: "head" "board" "panel";
    }
    .game.hint-card-open { grid-template-areas: "head" "board" "panel" "hint"; }
    .game.hint-sidebar-open {
        grid-template-columns: var(--panel-size) var(--hint-size);
        grid-template-areas: "head head" "board hint" "panel hint";
    }
    .game.side {
        grid-template-columns: var(--board-size) var(--panel-size);
        grid-template-rows: auto auto minmax(0, 1fr);
        grid-template-areas: "board head" "board panel" "board hint";
    }
    .game-header { grid-area: head; min-width: 0; margin-bottom: var(--head-gap, 0px); }
    .board-area { grid-area: board; justify-self: center; }
    .play-panel { grid-area: panel; min-width: 0; display: flex; flex-direction: column; gap: 6px; }
    .hint-sidebar, .hint-card { grid-area: hint; min-width: 0; height: var(--hint-height); }

    /* ---- Header ---- */
    .nav-row { display: flex; align-items: center; gap: 4px; min-height: 44px; }
    .header-brand { flex: 1; min-width: 0; display: flex; flex-direction: column; align-items: center; }
    .side .header-brand { align-items: flex-start; }
    .header-brand h1 { font-size: clamp(1rem, 5.3vw, 1.15rem); line-height: 1.3; font-weight: 700; letter-spacing: -0.02em; color: rgb(var(--colour-accent-primary)); max-width: 100%; overflow: hidden; text-overflow: ellipsis; white-space: nowrap; }
    .game-header-puzzle-title { max-width: 100%; min-height: 24px; border: none; background: none; cursor: pointer; font-size: 0.8rem; font-weight: 600; color: rgba(var(--colour-text-primary), 0.8); overflow: hidden; text-overflow: ellipsis; white-space: nowrap; text-decoration: underline; text-underline-offset: 0.2em; }
    .icon-btn {
        width: 44px; height: 44px; flex-shrink: 0; display: inline-flex; align-items: center; justify-content: center;
        border: none; border-radius: 10px; background: transparent; color: rgba(var(--colour-text-primary), 0.85); font-size: 1.1rem; cursor: pointer;
    }
    .icon-btn:hover { background: rgba(var(--colour-accent-desat), var(--colour-btn-opacity)); }
    .game-info { display: flex; flex-wrap: wrap; align-items: center; justify-content: center; gap: 2px 12px; min-height: 20px; font-size: 0.78rem; color: rgba(var(--colour-text-primary), 0.8); }
    .game-info .category { padding: 1px 8px; border-radius: 4px; font-size: 0.7rem; }
    .stat-badge { display: inline-flex; align-items: center; gap: 4px; font-variant-numeric: tabular-nums; }
    .stat-badge .difficulty { color: inherit; font-size: inherit; }

    /* ---- Board. Sizes are BoardGeometry's, so the diagram drawn over it lines up. ---- */
    .sudoku-grid-container { position: relative; width: var(--board-size); height: var(--board-size); border-radius: calc(var(--u) * 10); background: rgba(var(--colour-bg-primary), 0.3); }
    .sudoku-grid { position: relative; z-index: 20; width: 100%; height: 100%; padding: calc(var(--u) * ${BoardGeometry.PAD}); display: flex; flex-direction: column; gap: calc(var(--u) * ${BoardGeometry.GAP}); }
    .sudoku-row { display: flex; gap: calc(var(--u) * ${BoardGeometry.GAP}); }
    .sudoku-row:nth-child(4), .sudoku-row:nth-child(7) { margin-top: calc(var(--u) * ${BoardGeometry.BOX_GAP - BoardGeometry.GAP}); }
    .cell:nth-child(4), .cell:nth-child(7) { margin-left: calc(var(--u) * ${BoardGeometry.BOX_GAP - BoardGeometry.GAP}); }
    /* The four lines between the 3×3 boxes, drawn in the middle of the wider gaps */
    .sudoku-grid-container::before, .sudoku-grid-container::after {
        --line: max(2px, calc(var(--u) * 4));
        content: ""; position: absolute; z-index: 5; pointer-events: none; border: 0 solid rgba(var(--colour-text-primary), 0.55);
    }
    .sudoku-grid-container::before { top: calc(var(--u) * 4); bottom: calc(var(--u) * 4); left: calc(100% / 3 - var(--line) / 2); right: calc(100% / 3 - var(--line) / 2); border-width: 0 var(--line); }
    .sudoku-grid-container::after { left: calc(var(--u) * 4); right: calc(var(--u) * 4); top: calc(100% / 3 - var(--line) / 2); bottom: calc(100% / 3 - var(--line) / 2); border-width: var(--line) 0; }

    .cell {
        width: calc(var(--u) * ${BoardGeometry.CELL}); height: calc(var(--u) * ${BoardGeometry.CELL}); flex: none; position: relative;
        display: flex; justify-content: center; align-items: center; cursor: pointer;
        border-radius: calc(var(--u) * 5); background: rgba(var(--colour-cell), 0.17);
    }
    .cell.given { background: rgba(var(--colour-cell), 0.34); }
    .cell:hover { background: rgba(var(--colour-cell), 0.42); }
    .theme-epaper .cell { box-shadow: inset 0 0 0 1px rgb(var(--colour-border)); }
    .cell.highlight-primary, .cell.hint-cover-area { background: rgba(var(--colour-accent-primary), 0.3); }
    .theme-epaper .cell.highlight-primary, .theme-epaper .cell.hint-cover-area { background: rgba(var(--colour-accent-primary), 0.17); }
    .cell.hint-region-highlight { background: rgba(var(--colour-accent-info), 0.15); }
    .cell.hint-solved-cell, .cell.hint-cell-target { background: rgba(var(--colour-accent-success), 0.35); box-shadow: inset 0 0 0 2px rgb(var(--colour-accent-success)); }
    .cell.hint-step-highlight, .cell.hint-cell-warning { background: rgba(var(--colour-accent-warning), 0.3); box-shadow: inset 0 0 0 2px rgb(var(--colour-accent-warning)); }
    .cell.hint-cell-primary { background: rgba(var(--colour-accent-info), 0.35); box-shadow: inset 0 0 0 2px rgb(var(--colour-accent-info)); }
    .theme-epaper .cell.hint-solved-cell, .theme-epaper .cell.hint-cell-target, .theme-epaper .cell.hint-step-highlight,
    .theme-epaper .cell.hint-cell-warning, .theme-epaper .cell.hint-cell-primary { background: rgba(var(--colour-accent-primary), 0.12); }
    .cell.all-candidates-covered {
        background-image: repeating-linear-gradient(45deg, rgba(var(--colour-accent-warning), 0.25), rgba(var(--colour-accent-warning), 0.25) 2px, transparent 2px, transparent 6px);
    }
    /* A wrong digit is also marked by a line across the corner, not by colour alone */
    .cell.mistake { background: rgba(var(--colour-accent-error), 0.35); box-shadow: inset 0 0 0 2px rgb(var(--colour-accent-error)); }
    .cell.mistake::after {
        content: ""; position: absolute; inset: 0; border-radius: inherit; pointer-events: none;
        background: linear-gradient(to bottom left, rgb(var(--colour-accent-error)) 14%, transparent 14.5%);
    }
    .cell.selected { box-shadow: inset 0 0 0 max(3px, calc(var(--u) * 6)) rgb(var(--colour-text-primary)); }
    .cell:focus-visible { outline: 3px solid rgb(var(--colour-focus)); outline-offset: 0; z-index: 1; }

    .cell-value { font-size: calc(var(--u) * 62); line-height: 1; font-weight: 600; color: rgb(var(--colour-text-primary)); }
    .cell.given .cell-value { font-weight: 700; }
    .cell.solved .cell-value { color: rgb(var(--colour-accent-primary)); color: color-mix(in srgb, rgb(var(--colour-accent-primary)) 75%, rgb(var(--colour-text-primary))); }
    .cell.mistake .cell-value { color: rgb(var(--colour-text-primary)); }
    .theme-epaper .cell.solved .cell-value { font-weight: 500; font-style: italic; }

    .candidates { width: 100%; height: 100%; padding: calc(var(--u) * ${BoardGeometry.CELL_PAD}); display: grid; grid-template: repeat(3, minmax(0, 1fr)) / repeat(3, minmax(0, 1fr)); }
    .candidate { display: flex; justify-content: center; align-items: center; min-width: 0; min-height: 0; font-size: calc(var(--u) * 29); line-height: 1; font-weight: 500; font-variant-numeric: tabular-nums; border-radius: calc(var(--u) * 5); color: rgba(var(--colour-text-primary), 0.9); }
    .candidate.hidden { visibility: hidden; }
    .candidate.pencil-highlight-primary, .candidate.hint-candidate-info { font-weight: 700; color: rgb(var(--colour-accent-info-text)); background: rgb(var(--colour-accent-info)); }
    .candidate.hint-solved, .candidate.hint-matching-not-eliminated, .candidate.hint-candidate-target { font-weight: 700; color: rgb(var(--colour-accent-success-text)); background: rgb(var(--colour-accent-success)); }
    .candidate.hint-candidate-highlight { font-weight: 700; color: rgb(var(--colour-accent-warning-text)); background: rgb(var(--colour-accent-warning)); }
    .candidate.pencil-highlight-primary, .candidate[class*="hint-"] { border-radius: 50%; }
    /* What a tap or a hint would remove is square instead of round, and struck through where that stays readable */
    .candidate.pencil-removal, .candidate.hint-elimination, .candidate.hint-candidate-elimination {
        font-weight: 700; color: rgb(var(--colour-accent-error-text)); background: rgb(var(--colour-accent-error)); border-radius: 0;
        text-decoration: line-through; text-decoration-thickness: max(1px, calc(var(--u) * 2));
    }
    .small-board .candidate { text-decoration: none !important; }

    .chain-lines-container { position: absolute; inset: 0; z-index: 10; pointer-events: none; }
    .chain-lines-overlay { display: block; width: 100%; height: 100%; }
    .board-chain-line { fill: none; stroke-width: 8; stroke-linecap: round; }
    .board-chain-line.strong-link { stroke: rgb(var(--colour-accent-success)); }
    .board-chain-line.weak-link { stroke: rgb(var(--colour-accent-warning)); stroke-dasharray: 5 15; }
    .board-candidate-highlight { opacity: 0.6; fill: rgb(var(--colour-accent-info)); }
    .board-candidate-highlight.group-off { fill: rgb(var(--colour-accent-success)); }
    .board-candidate-highlight.group-als { fill: rgb(var(--colour-accent-warning)); }
    .board-chain-line.svg-line-highlight { stroke-width: 14; }
    .board-candidate-highlight.svg-highlight { r: 20; opacity: 1; }

    .paused::before, .paused::after { opacity: 0.25; }
    .paused .cell { opacity: 0.4; }
    .pause-overlay { position: absolute; inset: 0; z-index: 100; display: flex; align-items: center; justify-content: center; padding: 12px; cursor: pointer; background: rgba(var(--colour-bg-primary), 0.6); }
    .pause-message { display: flex; flex-direction: column; align-items: center; gap: 12px; max-width: 22rem; text-align: center; }
    .pause-text { font-size: 1.6rem; font-weight: 700; }
    .pause-resume { display: inline-flex; align-items: center; gap: 8px; min-height: 48px; padding: 8px 24px; border: none; border-radius: 10px; font-size: 1.05rem; font-weight: 700; cursor: pointer; background: rgb(var(--colour-accent-primary)); color: rgb(var(--colour-accent-primary-text)); }
    .pause-notification { font-size: 0.82rem; line-height: 1.4; color: rgba(var(--colour-text-primary), 0.8); }

    /* ---- Controls ---- */
    .action-line { display: flex; flex-wrap: wrap; align-items: center; gap: 4px 8px; min-height: 44px; }
    .action-text { flex: 1 1 8.5rem; font-size: 0.85rem; line-height: 1.3; color: rgba(var(--colour-text-primary), 0.9); }
    .action-choice { flex: 1 1 15rem; display: grid; grid-template-columns: 1fr 1fr; gap: 4px; }
    .action-btn, .tool, .num-btn {
        border: none; border-radius: 8px; cursor: pointer; font-weight: 600;
        background: rgba(var(--colour-accent-desat), var(--colour-btn-opacity)); color: rgb(var(--colour-text-primary));
    }
    .action-btn { min-height: 44px; padding: 4px 10px; display: inline-flex; align-items: center; justify-content: center; gap: 6px; font-size: 0.82rem; }
    .action-btn:hover, .tool:hover { background: rgba(var(--colour-accent-desat), var(--colour-btn-hover-opacity)); }
    .action-btn.active, .tool.active, .num-btn.primary { background: rgb(var(--colour-accent-primary)); color: rgb(var(--colour-accent-primary-text)); }
    .action-btn.clear-btn { background: transparent; box-shadow: inset 0 0 0 1.5px rgba(var(--colour-text-primary), 0.5); }

    .controls { display: grid; grid-template-columns: repeat(6, minmax(0, 1fr)); gap: 4px; }
    .tool { min-width: 0; min-height: clamp(46px, 6.4vh, 60px); padding: 4px 1px; display: flex; flex-direction: column; align-items: center; justify-content: center; gap: 2px; }
    .tool .icon { font-size: 1.1rem; }
    .tool-label { max-width: 100%; font-size: 0.72rem; line-height: 1.1; text-align: center; overflow-wrap: anywhere; hyphens: auto; }
    .undo-btn { margin-inline-start: 6px; }
    .tool.disabled { color: rgba(var(--colour-text-primary), 0.45); background: rgba(var(--colour-accent-desat), 0.07); }
    .tool.loading .icon { animation: working 1.2s ease-in-out infinite; }
    @keyframes working { 50% { opacity: 0.3; } }

    .number-pad { display: grid; grid-template-columns: repeat(9, minmax(0, 1fr)); gap: 4px; }
    .num-btn { position: relative; min-width: 0; height: clamp(46px, 6.6vh, 62px); font-size: 1.5rem; font-variant-numeric: tabular-nums; }
    .num-btn:hover:not(.primary) { background: rgba(var(--colour-accent-desat), var(--colour-btn-hover-opacity)); }
    .num-btn.primary { font-weight: 800; }
    .num-btn .icon { position: absolute; top: 3px; inset-inline-end: 3px; font-size: 0.65rem; }
    .num-btn .icon svg { stroke-width: 3; }
    .num-btn.completed { cursor: default; color: rgba(var(--colour-text-primary), 0.45); background: transparent; box-shadow: inset 0 0 0 1px rgba(var(--colour-text-primary), 0.2); }

    .play-panel[inert] { opacity: 0.45; }

    /* Little room: the digits in a 3×3 block, or the least important lines left out */
    .square-pad .number-pad { grid-template-columns: repeat(3, minmax(0, 1fr)); }
    .square-pad .num-btn { height: 44px; }
    .side.square-pad .tool { min-height: 44px; }
    .side.square-pad .tool-label { display: none; }
    .side .action-line { min-height: 0; }
    .side.square-pad .game-info, .tight .game-info, .side:has(.hint-card) .game-info { display: none; }
    .tight .action-line:not(:has(button)), .side:has(.hint-card) .action-line:not(:has(button)) { display: none; }

    /* ---- Hints ---- */
    .hint-sidebar, .hint-card { display: flex; flex-direction: column; gap: 8px; padding: 6px 12px 12px; border-radius: 12px; background: rgba(var(--colour-cell), 0.14); overflow: hidden; }
    .hint-card { padding: 4px 10px 10px; gap: 4px; }
    .hint-sidebar-header, .explanation-view-header { display: flex; align-items: center; gap: 8px; }
    .hint-card-header { display: flex; align-items: center; gap: 4px; }
    .hint-title { flex: 1; min-width: 0; font-size: 0.95rem; line-height: 1.25; font-weight: 700; color: rgb(var(--colour-text-primary)); }
    .hint-card .hint-title, .stepped .hint-title { display: flex; flex-direction: column; align-items: center; text-align: center; }
    .hint-count, .hint-position, .step-indicator { font-size: 0.8rem; font-weight: 500; color: rgba(var(--colour-text-primary), 0.8); }
    .hint-sidebar .hint-position { flex: 1; text-align: center; }
    .hint-list { flex: 1; min-height: 0; overflow-y: auto; display: flex; flex-direction: column; gap: 6px; padding: 3px; }
    .hint-item { flex-shrink: 0; border-radius: 8px; background: rgba(var(--colour-cell), 0.2); }
    .hint-item.selected { box-shadow: inset 0 0 0 2px rgb(var(--colour-accent-primary)); background: rgba(var(--colour-accent-primary), 0.18); }
    .hint-item-header { width: 100%; min-height: 44px; padding: 8px 12px; border: none; border-radius: 8px; background: none; color: rgb(var(--colour-text-primary)); text-align: start; cursor: pointer; }
    .hint-item-header:hover { background: rgba(var(--colour-cell), 0.25); }
    .hint-technique { font-size: 0.95rem; font-weight: 600; }
    .hint-item-expanded { padding: 0 12px 12px; display: flex; flex-direction: column; gap: 8px; }
    .hint-explain-btn, .explanation-back-btn { min-height: 44px; padding: 6px 14px; border: none; border-radius: 8px; font-size: 0.9rem; font-weight: 600; cursor: pointer; }
    .hint-explain-btn { background: rgb(var(--colour-accent-primary)); color: rgb(var(--colour-accent-primary-text)); }
    .explanation-back-btn { background: rgba(var(--colour-accent-desat), var(--colour-btn-opacity)); color: rgb(var(--colour-text-primary)); }
    .hint-nav-btn, .explanation-nav-btn { min-width: 48px; height: 44px; flex-shrink: 0; display: inline-flex; align-items: center; justify-content: center; border: none; border-radius: 8px; font-size: 1.1rem; cursor: pointer; background: rgba(var(--colour-accent-desat), var(--colour-btn-opacity)); color: rgb(var(--colour-text-primary)); }
    .hint-nav-btn.disabled, .explanation-nav-btn.disabled { opacity: 0.4; cursor: default; }
    .explanation-nav { display: flex; align-items: center; justify-content: space-between; gap: 8px; flex-shrink: 0; }
    .explanation-view { flex: 1; min-height: 0; display: flex; flex-direction: column; gap: 8px; }
    .explanation-step-content, .hint-card-body { flex: 1; min-height: 0; overflow-y: auto; padding: 3px; display: flex; flex-direction: column; gap: 8px; }
    .explanation-step-content > *, .hint-card-body > * { flex-shrink: 0; }
    .explanation-technique-name { flex: none; font-size: 1.05rem; }
    .explanation-technique-desc, .step-description { font-size: 0.9rem; line-height: 1.5; color: rgba(var(--colour-text-primary), 0.92); white-space: pre-line; }
    .step-title { font-size: 0.95rem; font-weight: 700; }
    .explanation-step-content .step-title { padding-top: 8px; border-top: 1px solid rgba(var(--colour-text-primary), 0.2); }
    .inline-eureka, .explanation-eureka { padding: 8px; border-radius: 6px; overflow-x: auto; font: 0.78rem/1.4 'JetBrains Mono', 'Fira Code', monospace; background: rgba(var(--colour-cell), 0.2); }
    .hint-empty { padding: 16px; text-align: center; font-size: 0.9rem; line-height: 1.5; color: rgba(var(--colour-text-primary), 0.85); }
    .hint-loading-subtitle { margin-top: 6px; }
    /* Cells, digits and chains are written left to right in every language */
    .cell-ref, .digit-ref, .chain-cell-ref, .chain-link-ref { direction: ltr; unicode-bidi: isolate; }
    [dir="rtl"] .hint-nav-btn .icon, [dir="rtl"] .explanation-nav-btn .icon, [dir="rtl"] .undo-btn .icon { transform: scaleX(-1); }

    /* ---- Other screens ---- */
    .sudoku-container { width: min(100%, 760px); height: 100%; margin: 0 auto; padding: calc(10px + env(safe-area-inset-top)) 12px calc(16px + env(safe-area-inset-bottom)); overflow-y: auto; }
    .header { display: grid; grid-template-columns: minmax(max-content, 1fr) auto minmax(0, 1fr); align-items: center; gap: 8px; margin-bottom: 12px; }
    .header h1 { font-size: 1.3rem; font-weight: 700; text-align: center; color: rgb(var(--colour-accent-primary)); }
    .header .back-btn { justify-self: start; min-height: 44px; }
    .mode-btn, .settings-nav-btn, .tab-btn, .play-btn, .resume-btn, .delete-btn, .info-btn, .game-title, .puzzle-num-select, .copy-btn, .paste-btn, .load-btn, .export-scope-btn, .export-format-btn { min-height: 44px; }
    .game-title, .puzzle-num-select { border: none; background: none; text-align: start; }
    .puzzle-num-select { min-width: 44px; }
    .game-title, .info-btn, .delete-btn, .puzzle-item .difficulty, .game-item .difficulty { color: rgb(var(--colour-text-primary)); }
    .puzzle-item, .game-item { flex-wrap: wrap; }
    .puzzle-item .puzzle-title { min-width: 5.2em; }
    .status { padding: 2px 6px; border-radius: 4px; font-size: 0.75rem; }

    /* ---- Messages and dialogs ---- */
    .toast {
        position: fixed; z-index: 1500; top: calc(8px + env(safe-area-inset-top)); left: 50%; transform: translateX(-50%); width: max-content; max-width: calc(100vw - 24px);
        padding: 10px 18px; border-radius: 10px; font-size: 0.95rem; font-weight: 600; text-align: center; pointer-events: none;
        background: rgb(var(--colour-text-primary)); color: rgb(var(--colour-bg-primary)); box-shadow: 0 4px 16px rgba(0, 0, 0, 0.35);
    }
    .modal-close { position: absolute; top: 8px; inset-inline-end: 8px; width: 44px; height: 44px; display: flex; align-items: center; justify-content: center; border: none; border-radius: 10px; background: transparent; color: rgb(var(--colour-text-primary)); font-size: 1.1rem; cursor: pointer; }
    .modal-close:hover { background: rgba(var(--colour-accent-desat), var(--colour-btn-opacity)); }
    .modal-content h1 { padding-inline: 32px; }
    .completion-icon { font-size: 2.5rem; color: rgb(var(--colour-accent-success)); }
    .about-version { text-align: center; margin-bottom: 12px; }
    .version-btn { min-height: 44px; padding: 6px 16px; border: none; border-radius: 8px; font-size: 0.9rem; font-weight: 600; cursor: pointer; background: rgba(var(--colour-accent-desat), var(--colour-btn-opacity)); color: rgb(var(--colour-text-primary)); }
    .button-help-icon, .button-help-icon .icon { gap: 4px; }
    .help-link { border: none; background: none; font: inherit; min-height: 44px; }

    .preset-modal { max-width: 540px; }
    .preset-modal h1 { font-size: 1.4rem; text-align: center; color: rgb(var(--colour-accent-primary)); }
    .preset-intro { margin: 8px 0 14px; text-align: center; font-size: 0.95rem; line-height: 1.45; }
    .preset-list { display: flex; flex-direction: column; gap: 8px; }
    .preset-card { border-radius: 12px; box-shadow: inset 0 0 0 1px rgba(var(--colour-text-primary), 0.3); }
    .preset-card.active { box-shadow: inset 0 0 0 2px rgb(var(--colour-accent-primary)); }
    .preset-btn { width: 100%; min-height: 56px; padding: 12px 14px; border: none; border-radius: 12px; background: none; color: rgb(var(--colour-text-primary)); text-align: start; cursor: pointer; display: flex; flex-direction: column; gap: 3px; }
    .preset-btn:hover { background: rgba(var(--colour-accent-desat), 0.08); }
    .preset-name { display: flex; align-items: center; gap: 6px; font-size: 1.05rem; font-weight: 700; }
    .preset-desc { font-size: 0.9rem; line-height: 1.4; color: rgba(var(--colour-text-primary), 0.85); }
    .preset-details { padding: 0 14px 14px; font-size: 0.88rem; line-height: 1.5; }
    .preset-details h2 { font-size: 0.88rem; margin-bottom: 2px; }
    .preset-details ul { padding-inline-start: 1.2em; }
    .preset-details del { color: rgba(var(--colour-text-primary), 0.75); }
    [dir="rtl"] .change-arrow { display: inline-block; transform: scaleX(-1); }
    .preset-note { margin-top: 8px; color: rgba(var(--colour-text-primary), 0.85); }
    .completion-actions button, .modal-actions button { min-height: 44px; }
    .preset-modal .completion-actions { margin-top: 14px; }
    .preset-later { margin-top: 12px; text-align: center; font-size: 0.85rem; color: rgba(var(--colour-text-primary), 0.8); }

    .completion-actions .next-btn, .modal-actions .play-btn { background: rgb(var(--colour-accent-success)); color: rgb(var(--colour-accent-success-text)); }
    .category[class] { color: rgb(var(--colour-text-primary)); }
    .digit-ref { background: rgba(var(--colour-accent-secondary), 0.25); color: rgb(var(--colour-text-primary)); font-weight: 700; }
    .chain-link-ref { color: rgb(var(--colour-text-primary)); }

    /* ---- Daily challenges, progress and bookmarks ---- */
    .daily .section, .progress-screen .section { background: rgba(var(--colour-bg-tertiary), 0.1); border-radius: 12px; padding: 14px; margin-bottom: 14px; }
    .daily-card { display: flex; flex-wrap: wrap; align-items: center; gap: 10px 16px; }
    .section.daily-card { box-shadow: inset 0 0 0 1.5px rgba(var(--colour-accent-primary), 0.6); }
    .daily-card-text { flex: 1 1 11rem; min-width: 0; }
    .section.daily-card h2 { margin-bottom: 2px; font-size: 1rem; }
    .daily-date { font-size: 0.9rem; line-height: 1.35; }
    .daily-facts { display: flex; flex-wrap: wrap; align-items: center; gap: 4px 10px; margin-top: 5px; font-size: 0.85rem; }
    .daily-facts .category { padding: 1px 8px; border-radius: 4px; font-size: 0.75rem; }
    .day-state { display: inline-flex; align-items: center; gap: 4px; }
    .daily-card-actions { display: flex; flex-wrap: wrap; gap: 8px; }
    .daily-play, .daily-more, .clear-stats-btn { min-height: 44px; padding: 8px 16px; border: none; border-radius: 8px; font-size: 0.9rem; font-weight: 600; cursor: pointer; background: rgba(var(--colour-accent-desat), var(--colour-btn-opacity)); color: rgb(var(--colour-text-primary)); }
    .daily-play { background: rgb(var(--colour-accent-primary)); color: rgb(var(--colour-accent-primary-text)); }
    .daily-more:hover, .clear-stats-btn:hover { background: rgba(var(--colour-accent-desat), var(--colour-btn-hover-opacity)); }
    .daily-note, .progress-note { font-size: 0.85rem; line-height: 1.5; color: rgba(var(--colour-text-primary), 0.85); }
    .daily-card .daily-note { flex-basis: 100%; }
    .daily .toggle-label { min-height: 44px; font-size: 0.95rem; white-space: normal; }
    .streak { font-weight: 600; font-size: 0.95rem; line-height: 1.6; }

    .calendar-head { display: flex; align-items: center; justify-content: space-between; gap: 8px; margin-bottom: 8px; }
    .section .calendar-head h2 { margin: 0; font-size: 1rem; text-align: center; }
    .calendar { width: 100%; max-width: 480px; margin: 0 auto; table-layout: fixed; border-collapse: separate; border-spacing: 2px; }
    .calendar th { padding: 4px 0; font-size: 0.72rem; font-weight: 600; overflow: hidden; color: rgba(var(--colour-text-primary), 0.8); }
    .day { width: 100%; height: 48px; padding: 2px 0; display: flex; flex-direction: column; align-items: center; justify-content: center; gap: 1px; border: none; border-radius: 8px; cursor: pointer; background: rgba(var(--colour-cell), 0.17); color: rgb(var(--colour-text-primary)); }
    .day:hover:not([disabled]) { background: rgba(var(--colour-cell), 0.42); }
    .day-number { font-size: 0.92rem; line-height: 1.2; font-variant-numeric: tabular-nums; }
    .day-mark { height: 1rem; font-size: 0.8rem; line-height: 1; }
    .day.completed { background: rgba(var(--colour-accent-success), 0.3); }
    .day.completed .icon svg { stroke-width: 3; }
    .day.today .day-number { font-weight: 800; text-decoration: underline; text-underline-offset: 3px; text-decoration-thickness: 2px; }
    .day.selected { box-shadow: inset 0 0 0 2.5px rgb(var(--colour-accent-primary)); }
    .day[disabled] { cursor: default; background: none; color: rgba(var(--colour-text-primary), 0.5); }
    .calendar-legend { list-style: none; display: flex; flex-wrap: wrap; justify-content: center; gap: 4px 16px; margin-top: 10px; font-size: 0.82rem; }
    .calendar-legend li { display: flex; align-items: center; gap: 5px; }

    .progress-screen h3 { margin: 16px 0 8px; font-size: 0.95rem; }
    .progress-screen h4 { margin-bottom: 6px; font-size: 0.92rem; }
    .progress-screen .sources { grid-template-columns: repeat(3, minmax(0, 1fr)); margin-bottom: 0; }
    .progress-screen .sources .mode-btn { padding: 8px 4px; overflow-wrap: anywhere; }
    .progress-screen .section > ul:not([class]) { padding-inline-start: 1.2em; margin-bottom: 16px; font-size: 0.85rem; line-height: 1.5; color: rgba(var(--colour-text-primary), 0.85); }
    .progress-screen .section > .progress-note + .clear-stats-btn { margin-top: 14px; }
    .figures { display: grid; grid-template-columns: repeat(auto-fill, minmax(8.2rem, 1fr)); gap: 10px 14px; }
    .figures dt { font-size: 0.8rem; line-height: 1.3; color: rgba(var(--colour-text-primary), 0.82); }
    .figures dd { font-size: 1.15rem; line-height: 1.35; font-weight: 700; font-variant-numeric: tabular-nums; }
    .figure-note { display: block; font-size: 0.75rem; font-weight: 400; color: rgba(var(--colour-text-primary), 0.82); }
    .difficulty-group { padding: 12px 0; border-top: 1px solid rgba(var(--colour-text-primary), 0.18); }
    .difficulty-group .figures dd { font-size: 0.98rem; }
    .bar { height: 6px; margin: 4px 0 8px; border-radius: 3px; overflow: hidden; background: rgba(var(--colour-text-primary), 0.18); }
    .bar > div { height: 100%; border-radius: 3px; background: rgb(var(--colour-accent-primary)); }
    .library-progress, .recent { list-style: none; font-size: 0.88rem; }
    .library-progress li { display: flex; flex-wrap: wrap; justify-content: space-between; gap: 2px 12px; }
    .library-progress .bar { flex-basis: 100%; }
    .recent li { padding: 8px 0; border-top: 1px solid rgba(var(--colour-text-primary), 0.18); line-height: 1.45; }
    .recent-head { display: flex; flex-wrap: wrap; justify-content: space-between; gap: 2px 12px; }
    .recent-facts { display: flex; flex-wrap: wrap; gap: 0 14px; font-size: 0.82rem; color: rgba(var(--colour-text-primary), 0.85); }
    .category-progress { display: flex; flex-wrap: wrap; align-items: center; gap: 4px 12px; margin-bottom: 10px; font-size: 0.88rem; }
    .category-progress .bar { flex: 1 1 5rem; margin: 0; }

    /* ---- Learn: guide, lessons and practice ---- */
    .learn { width: min(100%, 1240px); }
    .learn .section { background: rgba(var(--colour-bg-tertiary), 0.1); border-radius: 12px; padding: 14px; margin-bottom: 14px; }
    .learn[data-screen="learn"] > * { max-width: 760px; margin-inline: auto; }
    .learn .header h1 { overflow-wrap: anywhere; }
    .learn p { font-size: 0.92rem; line-height: 1.5; }
    .learn [hidden] { display: none; }
    .learn-intro { margin-bottom: 14px; }
    .learn-btn { min-height: 44px; padding: 8px 14px; display: inline-flex; align-items: center; justify-content: center; gap: 6px; border: none; border-radius: 8px; font-size: 0.9rem; font-weight: 600; text-align: center; cursor: pointer; background: rgba(var(--colour-accent-desat), var(--colour-btn-opacity)); color: rgb(var(--colour-text-primary)); }
    .learn-btn:hover { background: rgba(var(--colour-accent-desat), var(--colour-btn-hover-opacity)); }
    .learn-btn.main { background: rgb(var(--colour-accent-primary)); color: rgb(var(--colour-accent-primary-text)); }
    .learn-btn.disabled { cursor: default; background: transparent; color: rgba(var(--colour-text-primary), 0.5); box-shadow: inset 0 0 0 1px rgba(var(--colour-text-primary), 0.25); }
    .learn-actions { display: flex; flex-wrap: wrap; gap: 8px; }
    .learn-basics summary { min-height: 32px; display: flex; align-items: center; cursor: pointer; }
    .learn-basics summary::before { content: "+"; width: 1.4em; font-size: 1.2rem; font-weight: 700; }
    .learn-basics[open] summary::before { content: "−"; }
    .learn .section.learn-basics h2 { margin: 0; }
    .learn-basics h3 { margin: 10px 0 2px; font-size: 0.95rem; }
    .learn-review { display: flex; flex-wrap: wrap; align-items: center; gap: 10px 16px; }
    .learn-review > div { flex: 1 1 14rem; min-width: 0; }
    .learn-search { margin-bottom: 14px; }
    .learn-search label { display: block; margin-bottom: 4px; font-size: 0.92rem; font-weight: 600; }
    .learn-search input { width: 100%; min-height: 48px; padding: 8px 12px; border: 1.5px solid rgba(var(--colour-text-primary), 0.5); border-radius: 8px; font: inherit; font-size: 1rem; background: rgba(var(--colour-bg-primary), 0.4); color: rgb(var(--colour-text-primary)); }
    .learn-found { margin-top: 4px; font-size: 0.85rem; }
    .learn-tier h2 .category { padding: 2px 10px; border-radius: 4px; font-size: 0.85rem; }
    .learn-family h3 { margin: 12px 0 0; font-size: 0.85rem; font-weight: 600; color: rgba(var(--colour-text-primary), 0.82); }
    .learn-family ul { list-style: none; }
    .learn-family > ul > li { padding: 10px 0; border-top: 1px solid rgba(var(--colour-text-primary), 0.18); display: flex; flex-direction: column; gap: 5px; }
    .learn-family h3 + ul { margin-top: 4px; }
    .learn-family h4 { font-size: 1.02rem; }
    .learn-family h4:focus { outline: 3px solid rgb(var(--colour-focus)); outline-offset: 2px; }
    .learn-english { display: inline-block; margin-inline: 8px; font-size: 0.82rem; font-weight: 400; color: rgba(var(--colour-text-primary), 0.82); }
    .learn .learn-kind { display: flex; align-items: center; gap: 6px; font-size: 0.82rem; color: rgba(var(--colour-text-primary), 0.85); }
    .learn-counts { display: flex; flex-wrap: wrap; gap: 2px 14px; font-size: 0.82rem; }
    .learn-counts li { display: flex; align-items: center; gap: 4px; }
    .learn-progress p, .learn-session p { margin-bottom: 10px; }
    .learn-progress .learn-basics { margin-top: 8px; }
    .learn-progress .learn-basics summary { min-height: 44px; font-weight: 600; }
    .learn-figures { list-style: none; margin-bottom: 12px; }
    .learn .learn-figures li + li h3, .learn-figures > li { margin-top: 8px; }
    .learn .learn-figures .learn-counts li { margin-top: 0; }
    .learn-choices { display: flex; flex-wrap: wrap; gap: 8px; }
    .learn .section > h2 + .learn-choices { margin-top: 8px; }
    .learn-option { justify-content: flex-start; text-align: start; }
    .learn-option.on { box-shadow: inset 0 0 0 3px rgb(var(--colour-accent-primary)); }
    .learn-check { display: flex; align-items: center; gap: 10px; min-height: 44px; font-weight: 600; cursor: pointer; }
    .learn-questions { margin: 8px 0 12px; padding-inline-start: 1.8em; font-size: 0.92rem; line-height: 1.6; }
    .learn .learn-totals { font-size: 1rem; font-weight: 600; }
    .learn[data-screen="learn-setup"] > *, .learn[data-screen="learn-summary"] > * { max-width: 760px; margin-inline: auto; }

    .learn-stage {
        --board-size: min(100vw - 24px, 560px); --u: calc(var(--board-size) / ${BoardGeometry.SIZE});
        display: grid; justify-content: center; gap: 10px 20px; grid-template-columns: minmax(0, var(--board-size));
    }
    .learn-panel { display: flex; flex-direction: column; gap: 10px; min-width: 0; }
    .learn-nav { display: grid; grid-template-columns: 1fr auto 1fr; align-items: center; gap: 8px; }
    .learn-nav .learn-btn { min-width: 0; }
    .learn-text h2 { margin-bottom: 2px; font-size: 1.02rem; }
    .learn-compare { margin-top: 8px; padding-inline-start: 10px; border-inline-start: 3px solid rgb(var(--colour-accent-primary)); }
    .learn-legend { padding: 8px 12px; border-radius: 8px; background: rgba(var(--colour-cell), 0.17); font-size: 0.86rem; line-height: 1.5; }
    .learn-legend h3 { font-size: 0.86rem; }
    .learn-legend ul { padding-inline-start: 1.1em; }
    .learn .learn-source, .learn .learn-how, .learn .learn-count { font-size: 0.82rem; color: rgba(var(--colour-text-primary), 0.85); }
    .learn .learn-question { font-size: 1rem; font-weight: 600; line-height: 1.4; }
    .learn .learn-answer { font-weight: 600; }
    .learn-feedback { display: flex; align-items: flex-start; gap: 8px; padding: 10px 12px; border-radius: 8px; background: rgba(var(--colour-cell), 0.2); box-shadow: inset 0 0 0 2px rgba(var(--colour-text-primary), 0.55); }
    .learn-feedback.right { box-shadow: inset 0 0 0 2px rgb(var(--colour-accent-success)); }
    .learn-stage .num-btn { min-height: calc(1.5rem + 16px); padding-top: 12px; line-height: 1; }
    .learn-stage .num-btn .icon { top: 2px; font-size: 11px; }
    .learn-stage .num-btn.disabled { color: rgba(var(--colour-text-primary), 0.45); background: rgba(var(--colour-accent-desat), 0.07); }
    /* Beside the board where there is room for both */
    @media (min-width: 900px), (min-width: 600px) and (max-height: 520px) {
        .learn-stage { --board-size: clamp(240px, min(100dvh - 86px, 100vw - 390px), 640px); grid-template-columns: var(--board-size) minmax(0, 500px); }
        .learn-board { grid-row: 1 / span 2; }
        .practice { grid-template-rows: auto 1fr; }
        .practice .learn-board { grid-column: 1; }
        .practice .learn-ask, .practice .learn-panel { grid-column: 2; }
    }
    @media (min-width: 600px) and (max-height: 520px) {
        .learn .header { margin-bottom: 6px; }
        .learn { padding-top: calc(4px + env(safe-area-inset-top)); }
        .learn-stage { --board-size: clamp(240px, min(100dvh - 64px, 100vw - 330px), 640px); }
    }

    /* Looking back at a solve */
    .review-solve { display: block; min-height: 44px; margin: 0 auto 12px; padding: 8px 14px; border: none; border-radius: 8px; font-size: 0.95rem; font-weight: 600; text-decoration: underline; text-underline-offset: 3px; cursor: pointer; background: transparent; color: rgb(var(--colour-text-primary)); }
    .review-nav { display: grid; grid-template-columns: 48px 48px 1fr 48px 48px; align-items: center; gap: 6px; }
    .review-nav .learn-btn { padding: 0; }
    .review-nav .step-indicator { min-width: 0; text-align: center; }
    [dir="rtl"] .review-nav .icon { transform: scaleX(-1); }
    .review .learn-text h2:focus { outline: 3px solid rgb(var(--colour-focus)); outline-offset: 2px; }
    .review .learn-text p + h2 { margin-top: 8px; }
    .review-entry { display: flex; flex-wrap: wrap; align-items: center; justify-content: space-between; gap: 6px 12px; }
    .review-entry > div { flex: 1 1 10rem; min-width: 0; overflow-wrap: anywhere; }
    .reviews .progress-note { margin-top: 8px; }
    .reviews .clear-stats-btn { margin-top: 14px; }

    /* Each kind of mark has an outline or shape of its own, so that none depends on colour */
    .learn-board .cell { cursor: default; }
    .learn:not(.review) .learn-stage.practice .learn-board .cell { cursor: pointer; }
    .cell.mark-area { background: rgba(var(--colour-accent-info), 0.22); }
    .cell.mark-cover { background-image: repeating-linear-gradient(45deg, rgba(var(--colour-text-primary), 0.13), rgba(var(--colour-text-primary), 0.13) 2px, transparent 2px, transparent 7px); }
    .cell.mark-pattern::before, .cell.mark-place::before, .cell.mark-lookalike::before { content: ""; position: absolute; inset: 0; border-radius: inherit; pointer-events: none; border: max(2px, calc(var(--u) * 5)) solid rgb(var(--colour-accent-info)); }
    .cell.mark-place::before { border: max(3px, calc(var(--u) * 8)) double rgb(var(--colour-accent-success)); }
    .cell.mark-end::before { content: ""; position: absolute; inset: 0; border-radius: 50%; pointer-events: none; border: max(3px, calc(var(--u) * 8)) double rgb(var(--colour-accent-info)); }
    .learn-links { position: absolute; inset: 0; z-index: 1; pointer-events: none; }
    .learn-board .cell-value, .learn-board .candidates { position: relative; z-index: 2; }
    .learn-links svg { display: block; width: 100%; height: 100%; }
    .learn-links .link-edge { fill: none; stroke: rgb(var(--colour-accent-info)); stroke-width: 12; }
    .learn-links .link-core { fill: none; stroke: rgb(var(--colour-bg-primary)); stroke-width: 4; }
    .cell.mark-lookalike::before { border-style: dashed; border-color: rgb(var(--colour-accent-warning)); }
    .cell.mark-blocker::before { content: ""; position: absolute; inset: auto 12% 8%; height: max(2px, calc(var(--u) * 6)); border-radius: 2px; pointer-events: none; background: rgb(var(--colour-accent-info)); }
    .cell.mark-next::after { content: ""; position: absolute; inset: max(3px, calc(var(--u) * 9)); border-radius: inherit; pointer-events: none; border: max(2px, calc(var(--u) * 6)) dotted rgb(var(--colour-text-primary)); }
    .candidate.mark-pattern { font-weight: 700; border-radius: 50%; color: rgb(var(--colour-accent-info-text)); background: rgb(var(--colour-accent-info)); }
    .candidate.mark-lookalike { font-weight: 700; border-radius: 50%; box-shadow: inset 0 0 0 max(1px, calc(var(--u) * 3)) rgb(var(--colour-accent-warning)); }
    .candidate.mark-place { font-weight: 700; border-radius: 50%; color: rgb(var(--colour-accent-success-text)); background: rgb(var(--colour-accent-success)); outline: max(1px, calc(var(--u) * 2)) solid rgb(var(--colour-text-primary)); }
    .candidate.mark-remove { font-weight: 700; border-radius: 0; color: rgb(var(--colour-accent-error-text)); background: rgb(var(--colour-accent-error)); text-decoration: line-through; text-decoration-thickness: max(1px, calc(var(--u) * 2)); }

    .candidate.chosen { outline: max(1px, calc(var(--u) * 4)) solid rgb(var(--colour-text-primary)); }

    /* Step-by-step hints and what is said about a search that failed */
    .stepped-nav .learn-btn { flex: 1 1 0; min-width: 0; padding-inline: 6px; }
    .game:has(.stepped) .cell.hint-region-highlight:not(.selected) { background: rgba(var(--colour-accent-info), 0.28); box-shadow: inset 0 0 0 max(1px, calc(var(--u) * 3)) rgb(var(--colour-accent-info)); }
    .hint-stage { display: flex; flex-direction: column; align-items: flex-start; gap: 5px; padding-bottom: 8px; border-bottom: 1px solid rgba(var(--colour-text-primary), 0.2); }
    .hint-note { font-size: 0.82rem; line-height: 1.4; color: rgba(var(--colour-text-primary), 0.85); }
    .hint-problem { display: flex; flex-direction: column; align-items: center; gap: 8px; padding: 8px; font-size: 0.9rem; line-height: 1.45; text-align: center; }
    .lesson-link { align-self: flex-start; }
    .learn-help h3 { margin-top: 12px; }
    .learn-help .learn-btn { margin-top: 8px; }

    .bookmark-btn.on { color: rgb(var(--colour-accent-primary)); }
    .puzzle-details-section .bookmark-btn, .info-bookmark { margin-bottom: 10px; }
    .info-bookmark { text-align: center; }
    /* Beside a small board the header has no room for it; the puzzle details still offer it */
    .side.square-pad .bookmark-btn { display: none; }
    .personal-best { display: flex; align-items: center; justify-content: center; gap: 6px; }
    .completion-modal .completion-content .personal-best, .completion-modal .completion-content .streak { margin-bottom: 10px; font-size: 0.92rem; font-weight: 600; line-height: 1.4; color: rgb(var(--colour-text-primary)); }

    /* Short, wide windows: the play styles side by side, so that Skip is in view */
    @media (max-height: 480px) and (min-width: 600px) {
        .preset-modal { max-width: 800px; padding: 12px 20px; }
        .preset-modal h1 { font-size: 1.15rem; }
        .preset-intro { margin: 4px 0 8px; font-size: 0.85rem; }
        .preset-later { margin-top: 6px; }
        .preset-modal .completion-actions { margin-top: 8px; }
        .preset-list { display: grid; grid-template-columns: repeat(3, minmax(0, 1fr)); align-items: start; }
        .preset-list:has(.active) { grid-template-columns: 1fr; }
    }
    @media (max-width: 480px) {
        .modal-overlay { padding: 10px; }
        .puzzle-item { gap: 6px; padding-inline: 8px; }
        .puzzle-num-select { min-width: 36px; padding-inline: 2px; }
        .modal-content { padding: 18px 16px; max-height: calc(100dvh - 20px); }
        .preset-btn { padding: 10px 12px; min-height: 50px; }
    }
    @media (prefers-reduced-motion: reduce) {
        *, *::before, *::after { animation: none !important; transition: none !important; scroll-behavior: auto !important; }
    }
    @media (forced-colors: active) {
        .learn-btn { border: 1px solid ButtonBorder; }
        .learn-btn.disabled { color: GrayText; border-color: GrayText; }
        .learn-btn.main:not(.disabled) { outline: 2px solid Highlight; outline-offset: -3px; }
        .cell.mark-area { border: 2px solid CanvasText; }
        .cell.mark-blocker::before { background: CanvasText; forced-color-adjust: none; }
        .review-solve { border: 1px solid ButtonBorder; }
        .candidate.mark-pattern, .candidate.mark-lookalike, .candidate.mark-place, .candidate.mark-remove { forced-color-adjust: none; }
        .cell, .tool, .num-btn, .action-btn, .mode-btn { border: 1px solid ButtonBorder; }
        .cell.selected, .tool.active, .num-btn.primary, .action-btn.active, .mode-btn.active, .hint-item.selected, .preset-card.active { outline: 3px solid Highlight; outline-offset: -3px; }
        .sudoku-grid-container::before, .sudoku-grid-container::after { border-color: CanvasText; }
        .day { border: 1px solid ButtonBorder; }
        .day.selected { outline: 3px solid Highlight; outline-offset: -3px; }
        .bar { border: 1px solid CanvasText; }
        .bar > div { background: Highlight; forced-color-adjust: none; }
        .candidate.pencil-removal, .candidate.hint-elimination, .candidate.hint-candidate-elimination { forced-color-adjust: none; }
    }
"""
