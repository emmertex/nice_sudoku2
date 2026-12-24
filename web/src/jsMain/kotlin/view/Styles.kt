package view


val CSS_STYLES = """
    * {
        box-sizing: border-box;
        margin: 0;
        padding: 0;
    }

    /* Touch support fixes for Firefox and other browsers */
    html {
        touch-action: manipulation;
        -webkit-tap-highlight-color: transparent;
    }

    button, .cell {
        touch-action: manipulation;
        -webkit-tap-highlight-color: transparent;
        user-select: none;
        -webkit-user-select: none;
    }

    :root {

        /* Theme colours — defaults match DARK (applyTheme overwrites at runtime) */
        --colour-bg-primary: 5, 5, 5;
        --colour-bg-secondary: 26, 26, 26;
        --colour-bg-tertiary: 100, 100, 100;
        --colour-accent: 100, 181, 246;
        --colour-accent-primary: 100, 181, 246;
        --colour-accent-primary-text: 0, 0, 0;
        --colour-accent-secondary: 255, 82, 82;
        --colour-accent-tertiary: 255, 193, 7;
        --colour-accent-both: 255, 193, 7;
        --colour-text-primary: 255, 255, 255;
        --colour-text-secondary: 204, 204, 204;
        --colour-text-tertiary: 136, 136, 136;
        --colour-grid-yes: 96, 255, 96;
        --colour-grid-neutral: 64, 64, 64;
        --colour-grid-no: 255, 96, 96;
        /* Derived colours */
        --colour-accent-success: 96, 255, 96;
        --colour-accent-success-text: 0, 0, 0;
        --colour-accent-info: 100, 181, 246;
        --colour-accent-info-text: 0, 0, 0;
        --colour-accent-warning: 255, 193, 7;
        --colour-accent-warning-text: 0, 0, 0;
        --colour-accent-error: 255, 96, 96;
        --colour-accent-error-text: 0, 0, 0;
        --colour-border: 26, 26, 26;
        --colour-cell: 150, 150, 150;
        --colour-focus: 255, 193, 7;
        --board-size: min(92vw, 60vh, 900px);
        --panel-size: 300px;
        --hint-size: 300px;
        --hint-height: 200px;
        --colour-shadow: 0, 0, 0;
        --colour-shadow-opacity: 0.5;
        --epaper-invert-selection: 0;
        --colour-accent-desat: 255, 255, 255;
        --colour-btn-opacity: 0.2;
        --colour-btn-hover-opacity: 0.35;
        --gradient-bg: linear-gradient(135deg, rgb(5, 5, 5) 0%, rgb(26, 26, 26) 100%);
    }

    .nav-btn, .back-btn {
        padding: clamp(6px, 1.5vmin, 12px) clamp(8px, 2vmin, 16px);
        border: none;
        border-radius: clamp(4px, 1vmin, 8px);
        font-size: clamp(0.65rem, calc(0.6rem + 0.5vmin), 0.9rem);
        font-weight: 600;
        cursor: pointer;
        background: rgba(var(--colour-accent-desat), var(--colour-btn-opacity));
        color: rgba(var(--colour-text-primary), 0.8);
        transition: all 0.15s ease;
    }

    .nav-btn:hover, .back-btn:hover {
        background: rgba(var(--colour-accent-desat), var(--colour-btn-hover-opacity));
    }

    .category {
        font-weight: 600;
        text-transform: uppercase;
        letter-spacing: 0.05em;
    }

    .category.beginner { background: rgba(var(--colour-accent-info), 0.25); color: rgb(var(--colour-accent-info)); }
    .category.easy { background: rgba(var(--colour-accent-info), 0.35); color: rgb(var(--colour-accent-info)); }
    .category.medium { background: rgba(var(--colour-accent-success), 0.3); color: rgb(var(--colour-accent-success)); }
    .category.tough { background: rgba(var(--colour-accent-warning), 0.3); color: rgb(var(--colour-accent-warning)); }
    .category.hard { background: rgba(var(--colour-accent-warning), 0.4); color: rgb(var(--colour-accent-warning)); }
    .category.expert { background: rgba(var(--colour-accent-error), 0.3); color: rgb(var(--colour-accent-error)); }
    .category.diabolical { background: rgba(var(--colour-accent-error), 0.45); color: rgb(var(--colour-accent-error)); }

    /* Info button in puzzle list */
    .info-btn {
        padding: 4px 8px;
        background: transparent;
        border: 1px solid rgba(var(--colour-border), 0.3);
        border-radius: 4px;
        color: rgba(var(--colour-text-primary), 0.82);
        cursor: pointer;
        font-size: 0.9em;
        transition: all 0.2s ease;
    }

    .info-btn:hover {
        background: rgba(var(--colour-accent-info), 0.2);
        border-color: rgb(var(--colour-accent-info));
        color: rgb(var(--colour-accent-info));
    }

    /* Puzzle title in list */
    .puzzle-title, .puzzle-title-link {
        font-weight: 500;
        color: rgba(var(--colour-text-primary), 0.9);
        flex: 1;
        overflow: hidden;
        text-overflow: ellipsis;
        white-space: nowrap;
    }

    .puzzle-title-link {
        color: rgb(var(--colour-accent-info));
        text-decoration: none;
    }

    .puzzle-title-link:hover {
        text-decoration: underline;
    }

    /* Puzzle info modal */
    .puzzle-info-modal {
        max-width: 450px;
    }

    .puzzle-info-modal h2 {
        text-align: center;
        margin-bottom: clamp(16px, 3vmin, 24px);
        color: rgb(var(--colour-text-primary));
    }

    .puzzle-info-modal h3 {
        margin: clamp(12px, 2vmin, 16px) 0 clamp(8px, 1.5vmin, 12px);
        color: rgba(var(--colour-text-primary), 0.8);
        font-size: 0.95em;
    }

    .info-grid {
        display: flex;
        flex-direction: column;
        gap: clamp(8px, 1.5vmin, 12px);
    }

    .info-row {
        display: flex;
        justify-content: space-between;
        align-items: center;
        padding: clamp(8px, 1.5vmin, 12px);
        background: rgba(var(--colour-bg-tertiary), 0.3);
        border-radius: 6px;
    }

    .info-row.full-width {
        flex-direction: column;
        align-items: flex-start;
        gap: clamp(6px, 1.2vmin, 10px);
    }

    .info-label {
        color: rgba(var(--colour-text-primary), 0.78);
        font-size: 0.9em;
    }

    .info-value {
        color: rgb(var(--colour-text-primary));
        font-weight: 500;
    }

    .info-value.description {
        font-weight: 400;
        line-height: 1.5;
        margin: 0;
    }

    .info-value.puzzle-id {
        font-family: monospace;
        font-size: 0.85em;
    }

    .info-value.link {
        color: rgb(var(--colour-accent-info));
        text-decoration: none;
    }

    .info-value.link:hover {
        text-decoration: underline;
    }

    .info-section {
        margin-top: clamp(8px, 1.5vmin, 12px);
    }

    .techniques-list {
        display: flex;
        flex-direction: column;
        gap: 4px;
        background: rgba(var(--colour-bg-tertiary), 0.2);
        border-radius: 6px;
        padding: clamp(8px, 1.5vmin, 12px);
    }

    .technique-row {
        display: flex;
        justify-content: space-between;
        align-items: center;
        padding: 4px 0;
    }

    .technique-name {
        color: rgba(var(--colour-text-primary), 0.8);
        font-size: 0.9em;
    }

    .technique-count {
        color: rgb(var(--colour-accent-info));
        font-weight: 600;
        font-size: 0.85em;
    }

    .modal-actions {
        display: flex;
        gap: clamp(8px, 1.5vmin, 12px);
        justify-content: center;
        margin-top: clamp(16px, 3vmin, 24px);
        padding-top: clamp(12px, 2vmin, 16px);
        border-top: 1px solid rgba(var(--colour-border), 0.2);
    }

    .modal-actions button {
        padding: clamp(10px, 2vmin, 14px) clamp(20px, 4vmin, 32px);
        border-radius: clamp(6px, 1.5vmin, 10px);
        font-size: clamp(0.9rem, calc(0.8rem + 0.4vmin), 1.05rem);
        font-weight: 600;
        cursor: pointer;
        transition: all 0.2s ease;
    }

    .modal-actions .close-btn {
        background: rgba(var(--colour-bg-tertiary), 0.5);
        border: 1px solid rgba(var(--colour-border), 0.3);
        color: rgb(var(--colour-text-primary));
    }

    .modal-actions .close-btn:hover {
        background: rgba(var(--colour-bg-tertiary), 0.8);
    }

    .modal-actions .play-btn {
        background: rgba(var(--colour-accent-success), 0.4);
        border: none;
        color: rgb(var(--colour-text-primary));
    }

    .modal-actions .play-btn:hover {
        background: rgb(var(--colour-accent-success));
    }

    /* Interactive chain notation styles */
    .interactive-description {
        line-height: 1.6;
    }

    .chain-cell-ref {
        background: rgba(var(--colour-accent-info), 0.2);
        padding: 2px 4px;
        border-radius: 4px;
        cursor: pointer;
        transition: all 0.15s ease;
        font-family: 'JetBrains Mono', 'Fira Code', monospace;
        font-size: 0.9em;
    }

    .chain-cell-ref:hover {
        background: rgba(var(--colour-accent-info), 0.5);
        box-shadow: 0 0 8px rgba(var(--colour-accent-info), 0.5);
    }

    .chain-link-ref {
        padding: 2px 6px;
        border-radius: 4px;
        cursor: pointer;
        transition: all 0.15s ease;
        font-weight: 600;
        font-size: 0.85em;
    }

    .chain-link-strong {
        background: rgba(var(--colour-accent-success-text), 0.2);
        color: rgb(var(--colour-accent-success));
    }

    .chain-link-strong:hover {
        background: rgba(var(--colour-accent-success-text), 0.5);
        box-shadow: 0 0 8px rgba(var(--colour-accent-success), 0.5);
    }

    .chain-link-weak {
        background: rgba(var(--colour-accent-warning-text), 0.2);
        color: rgb(var(--colour-accent-warning));
    }

    .chain-link-weak:hover {
        background: rgba(var(--colour-accent-warning-text), 0.5);
        box-shadow: 0 0 8px rgba(var(--colour-accent-warning), 0.5);
    }

    .chain-text, .desc-text {
        /* Normal text styling */
    }

    /* Interactive reference base styles */
    .interactive-ref {
        cursor: pointer;
        transition: all 0.15s ease;
    }

    /* Simple cell reference: R5C6 */
    .cell-ref {
        background: rgba(var(--colour-accent-info), 0.2);
        padding: 1px 4px;
        border-radius: 4px;
        font-family: 'JetBrains Mono', 'Fira Code', monospace;
        font-size: 0.9em;
    }

    .cell-ref:hover, .cell-ref.ref-hovered {
        background: rgba(var(--colour-accent-info), 0.5);
        box-shadow: 0 0 6px rgba(var(--colour-accent-info), 0.4);
    }

    /* Digit reference: {5, 7, 8} */
    .digit-ref {
        background: rgba(var(--colour-accent-secondary), 0.2);
        padding: 1px 4px;
        border-radius: 4px;
        font-family: 'JetBrains Mono', 'Fira Code', monospace;
        font-size: 0.9em;
        color: rgb(var(--colour-accent-secondary));
    }

    .digit-ref:hover, .digit-ref.ref-hovered {
        background: rgba(var(--colour-accent-secondary), 0.5);
        box-shadow: 0 0 6px rgba(var(--colour-accent-secondary), 0.4);
        color: rgb(var(--colour-accent-info-text));
    }

    /* House reference: Row 5, Column 7, Box 3 */
    .house-ref {
        background: rgba(var(--colour-accent-warning), 0.15);
        padding: 1px 4px;
        border-radius: 4px;
        font-weight: 500;
    }

    .house-ref:hover, .house-ref.ref-hovered {
        background: rgba(var(--colour-accent-warning), 0.4);
        box-shadow: 0 0 6px rgba(var(--colour-accent-warning), 0.4);
    }

    /* Hover highlights on grid */
    .cell.hover-highlight-cell {
        box-shadow: inset 0 0 0 2px rgba(var(--colour-accent-info), 0.8) !important;
        background: rgba(var(--colour-accent-info), 0.15) !important;
    }

    .cell.hover-highlight-house {
        background: rgba(var(--colour-accent-warning), 0.2) !important;
    }

    .cell.hover-highlight-digit-cell {
        box-shadow: inset 0 0 0 2px rgba(var(--colour-accent-secondary), 0.8) !important;
    }

    .candidate.hover-highlight-digit {
        background: rgba(var(--colour-accent-secondary), 0.6) !important;
        color: rgb(var(--colour-accent-info-text)) !important;
        border-radius: 50%;
        font-weight: bold;
    }

    /* Cell highlight from chain interaction */
    .cell.chain-node-highlight {
        box-shadow: inset 0 0 0 3px rgba(var(--colour-accent-info), 0.8), 0 0 12px rgba(var(--colour-accent-info), 0.6) !important;
    }

    .candidate.chain-candidate-highlight {
        background: rgba(var(--colour-accent-info), 0.7) !important;
        color: rgb(var(--colour-accent-info-text)) !important;
        border-radius: 50%;
        font-weight: bold;
    }

    /* Browser styles */
    .browser, .import-export, .settings {
        max-height: 100%;
        overflow-y: auto;
    }

    .browser .section, .import-export .section {
        background: rgba(var(--colour-bg-tertiary), 0.1);
        border-radius: clamp(6px, 1.5vmin, 12px);
        padding: clamp(10px, 2.5vmin, 20px);
        margin-bottom: clamp(10px, 2.5vmin, 20px);
    }

    .section h2 {
        color: rgb(var(--colour-text-primary));
        font-size: clamp(0.85rem, calc(0.8rem + 0.5vmin), 1.1rem);
        margin-bottom: clamp(8px, 2vmin, 16px);
    }

    .category-tabs {
        display: flex;
        gap: clamp(4px, 1vmin, 8px);
        margin-bottom: clamp(8px, 2vmin, 16px);
        flex-wrap: wrap;
    }

    .tab-btn {
        padding: clamp(6px, 1.5vmin, 12px) clamp(10px, 2.5vmin, 20px);
        border: none;
        border-radius: clamp(4px, 1vmin, 8px);
        font-size: clamp(0.65rem, calc(0.6rem + 0.5vmin), 0.9rem);
        font-weight: 600;
        cursor: pointer;
        background: rgba(var(--colour-bg-tertiary), 0.2);
        color: rgba(var(--colour-text-primary), 0.82);
        transition: all 0.15s ease;
    }

    .tab-btn:hover { background: rgba(var(--colour-bg-tertiary), 0.4); }
    .tab-btn.active {
        background: rgba(var(--colour-accent-primary), 0.4);
        color: rgb(var(--colour-text-primary));
    }

    .puzzle-list, .game-list {
        display: flex;
        flex-direction: column;
        gap: 8px;
        max-height: 300px;
        overflow-y: auto;
    }

    .puzzle-item, .game-item {
        display: flex;
        align-items: center;
        gap: 12px;
        padding: 10px 12px;
        background: rgba(var(--colour-bg-tertiary), 0.5);
        border-radius: 8px;
        transition: all 0.15s ease;
    }

    .puzzle-item:hover, .game-item:hover {
        background: rgba(var(--colour-bg-tertiary), 0.2);
    }

    .puzzle-item.completed { opacity: 0.85; }

    .puzzle-item-selected {
        outline: 2px solid rgba(var(--colour-accent-primary), 0.55);
        outline-offset: 1px;
    }

    .puzzle-num-select {
        cursor: pointer;
        text-decoration: underline;
        text-underline-offset: 2px;
    }

    .puzzle-num-select:hover {
        color: rgb(var(--colour-accent-primary));
    }

    .puzzle-details-section {
        margin-top: clamp(10px, 2vmin, 18px);
        padding: clamp(10px, 2vmin, 16px);
        background: rgba(var(--colour-bg-tertiary), 0.22);
        border-radius: clamp(6px, 1.2vmin, 10px);
    }

    .puzzle-details-section h2 {
        margin-bottom: clamp(6px, 1.5vmin, 10px);
    }

    .details-clear-btn {
        display: inline-block;
        margin-bottom: 10px;
        padding: 6px 12px;
        font-size: 0.75rem;
        border: none;
        border-radius: 6px;
        cursor: pointer;
        background: rgba(var(--colour-bg-tertiary), 0.35);
        color: rgba(var(--colour-text-primary), 0.85);
    }

    .details-clear-btn:hover {
        background: rgba(var(--colour-bg-tertiary), 0.5);
    }

    .detail-fields {
        display: flex;
        flex-direction: column;
        gap: 10px;
    }

    .detail-field-row {
        display: flex;
        flex-wrap: wrap;
        align-items: flex-start;
        gap: 8px 12px;
    }

    .detail-label {
        min-width: 6.5rem;
        color: rgba(var(--colour-text-primary), 0.75);
        font-size: 0.8rem;
    }

    .detail-input {
        flex: 1;
        min-width: 10rem;
        padding: 6px 10px;
        border-radius: 6px;
        border: 1px solid rgba(var(--colour-border), 0.35);
        background: rgba(var(--colour-bg-primary), 0.35);
        color: rgb(var(--colour-text-primary));
        font-size: 0.8rem;
    }

    .detail-textarea {
        flex: 1;
        min-width: 10rem;
        min-height: 4rem;
        padding: 6px 10px;
        border-radius: 6px;
        border: 1px solid rgba(var(--colour-border), 0.35);
        background: rgba(var(--colour-bg-primary), 0.35);
        color: rgb(var(--colour-text-primary));
        font-size: 0.8rem;
        resize: vertical;
    }

    .detail-value.detail-locked {
        color: rgba(var(--colour-text-primary), 0.85);
        font-size: 0.8rem;
        flex: 1;
        min-width: 10rem;
    }

    .detail-stats-row {
        display: flex;
        flex-wrap: wrap;
        gap: 8px 16px;
        margin: 12px 0 8px;
        align-items: center;
        font-size: 0.78rem;
    }

    .detail-stats-row .detail-label { min-width: auto; }

    .save-metadata-btn, .reset-puzzle-btn {
        margin-top: 8px;
        margin-inline-end: 8px;
        padding: 8px 14px;
        border: none;
        border-radius: 6px;
        font-size: 0.78rem;
        font-weight: 600;
        cursor: pointer;
        background: rgba(var(--colour-accent-desat), var(--colour-btn-opacity));
        color: rgba(var(--colour-text-primary), 0.85);
    }

    .save-metadata-btn:hover, .reset-puzzle-btn:hover {
        background: rgba(var(--colour-accent-desat), var(--colour-btn-hover-opacity));
    }

    .puzzle-num {
        color: rgba(var(--colour-text-primary), 0.78);
        font-size: 0.8rem;
        width: 30px;
    }

    .difficulty {
        color: rgb(var(--colour-accent-warning));
        font-size: 0.8rem;
    }

    .status.completed { background: rgba(var(--colour-accent-success), 1.0); color: rgb(var(--colour-accent-success-text)); }
    .status.progress { background: rgba(var(--colour-accent-warning), 1.0); color: rgb(var(--colour-accent-warning-text)); }

    /* Game item text elements */
    .game-item .progress {
        color: rgba(var(--colour-text-primary), 0.8);
        font-size: 0.8rem;
    }

    .game-item .time {
        color: rgba(var(--colour-text-primary), 0.78);
        font-size: 0.75rem;
    }

    .game-item .mistakes {
        color: rgba(var(--colour-text-primary), 0.78);
        font-size: 0.75rem;
    }

    .game-item .hints {
        color: rgba(var(--colour-text-primary), 0.78);
        font-size: 0.75rem;
    }

    .game-title {
        color: rgb(var(--colour-accent-info));
        font-weight: 600;
        font-size: 0.85rem;
        cursor: pointer;
    }

    .game-title:hover {
        text-decoration: underline;
    }

    .puzzle-title {
        color: rgb(var(--colour-text-primary));
        font-weight: 600;
        font-size: 0.85rem;
    }

    .puzzle-title-link {
        color: rgb(var(--colour-accent-info));
        font-weight: 600;
        font-size: 0.85rem;
        text-decoration: none;
    }

    .puzzle-title-link:hover {
        text-decoration: underline;
    }

    .info-btn {
        padding: 2px 8px;
        border: none;
        border-radius: 4px;
        font-size: 0.85rem;
        cursor: pointer;
        background: rgba(var(--colour-accent-info), 0.2);
        color: rgb(var(--colour-accent-info));
        transition: all 0.15s ease;
    }

    .info-btn:hover {
        background: rgba(var(--colour-accent-info), 0.3);
    }

    .play-btn, .resume-btn {
        margin-inline-start: auto;
        padding: 6px 12px;
        border: none;
        border-radius: 6px;
        font-size: 0.75rem;
        font-weight: 600;
        cursor: pointer;
        background: rgba(var(--colour-accent-desat), var(--colour-btn-opacity));
        color: rgba(var(--colour-text-primary), 0.8);
        transition: all 0.15s ease;
    }

    .play-btn:hover, .resume-btn:hover {
        background: rgba(var(--colour-accent-desat), var(--colour-btn-hover-opacity));
        transform: translateY(-1px);
    }

    .export-row {
        display: flex;
        gap: 8px;
    }

    .export-panel-scope, .export-panel-formats {
        display: flex;
        flex-wrap: wrap;
        gap: clamp(6px, 1.2vmin, 10px);
        margin-bottom: clamp(8px, 1.5vmin, 12px);
    }

    .export-scope-btn, .export-format-btn {
        padding: clamp(6px, 1.2vmin, 10px) clamp(8px, 1.8vmin, 14px);
        border: none;
        border-radius: clamp(4px, 1vmin, 8px);
        font-size: clamp(0.62rem, calc(0.58rem + 0.35vmin), 0.82rem);
        font-weight: 600;
        cursor: pointer;
        background: rgba(var(--colour-bg-tertiary), 0.25);
        color: rgba(var(--colour-text-primary), 0.72);
        transition: background 0.15s ease, color 0.15s ease;
    }

    .export-scope-btn:hover, .export-format-btn:hover {
        background: rgba(var(--colour-bg-tertiary), 0.4);
        color: rgb(var(--colour-text-primary));
    }

    .export-scope-btn.active, .export-format-btn.active {
        background: rgba(var(--colour-accent-primary), 0.38);
        color: rgb(var(--colour-text-primary));
    }

    .export-complete-hint {
        font-size: clamp(0.68rem, calc(0.65rem + 0.25vmin), 0.8rem);
        color: rgba(var(--colour-text-primary), 0.78);
        margin-bottom: clamp(8px, 1.5vmin, 14px);
        line-height: 1.45;
        max-width: 52rem;
    }

    .export-field {
        flex: 1;
        padding: 8px 12px;
        border: 1px solid rgba(var(--colour-border), 0.3);
        border-radius: 6px;
        background: rgba(var(--colour-bg-primary), 0.4);
        color: rgba(var(--colour-text-primary), 0.8);
        font-family: monospace;
        font-size: 0.75rem;
    }

    .copy-btn, .paste-btn, .load-btn {
        background: rgba(var(--colour-accent-desat), var(--colour-btn-opacity));
        color: rgba(var(--colour-text-primary), 0.8);
        padding: 8px 12px;
        border: none;
        border-radius: 6px;
        font-size: 0.75rem;
        font-weight: 600;
        cursor: pointer;
        transition: all 0.15s ease;
    }

    .copy-btn:hover, .paste-btn:hover, .load-btn:hover
    {
        background: rgba(var(--colour-accent-desat), var(--colour-btn-hover-opacity));
    }

    .hint {
        color: rgba(var(--colour-text-primary), 0.78);
        font-size: 0.75rem;
        margin-bottom: 8px;
    }

    .hint a,
    .hint a:visited,
    .hint a:hover,
    .hint a:active {
        color: rgb(var(--colour-accent-primary));
        text-decoration: none;
        transition: opacity 0.15s ease;
    }

    .hint a:hover {
        opacity: 0.8;
        text-decoration: underline;
    }

    .import-field {
        width: 100%;
        height: 80px;
        padding: 12px;
        border: 1px solid rgba(var(--colour-border), 0.3);
        border-radius: 8px;
        background: rgba(var(--colour-bg-primary), 0.4);
        color: rgba(var(--colour-text-primary), 0.8);
        font-family: monospace;
        font-size: 0.8rem;
        resize: none;
        margin-bottom: 12px;
    }

    .import-actions {
        display: flex;
        gap: 8px;
    }

    /* Settings screen styles */
    .settings .section {
        background: rgba(var(--colour-bg-tertiary), 0.1);
        border-radius: 12px;
        padding: 16px;
        margin-bottom: 16px;
    }

    .settings .section h2 {
        color: rgb(var(--colour-text-primary));
        font-size: 1rem;
        margin-bottom: 8px;
    }

    .setting-desc {
        color: rgba(var(--colour-text-primary), 0.78);
        font-size: 0.75rem;
        margin-bottom: 12px;
    }

    .nav-grid {
        display: grid;
        grid-template-columns: 1fr 1fr;
        gap: clamp(6px, 1.5vmin, 12px);
    }

    .settings-nav-btn {
        padding: clamp(10px, 2.5vmin, 20px);
        border: none;
        border-radius: clamp(6px, 1.5vmin, 12px);
        font-size: clamp(0.75rem, calc(0.7rem + 0.5vmin), 1rem);
        font-weight: 600;
        cursor: pointer;
        background: rgba(var(--colour-accent-desat), var(--colour-btn-opacity));
        color: rgba(var(--colour-text-primary), 0.8);
        transition: all 0.15s ease;
    }

    .settings-nav-btn:hover {
        background: rgba(var(--colour-accent-desat), var(--colour-btn-hover-opacity));
    }

    .mode-options {
        display: grid;
        grid-template-columns: 1fr 1fr;
        gap: clamp(4px, 1vmin, 8px);
        margin-bottom: clamp(8px, 2vmin, 16px);
    }

    .mode-btn {
        padding: clamp(8px, 2vmin, 16px) clamp(10px, 2.5vmin, 20px);
        border: none;
        border-radius: clamp(4px, 1vmin, 8px);
        font-size: 0.8rem;
        font-weight: 600;
        cursor: pointer;
        background: rgba(var(--colour-accent-desat), var(--colour-btn-opacity));
        color: rgba(var(--colour-text-primary), 0.82);
        transition: all 0.15s ease;
    }

    .mode-btn:hover {
        background: rgba(var(--colour-accent-desat), var(--colour-btn-hover-opacity));
    }

    .mode-btn.active {
        background: rgba(var(--colour-accent-primary), 0.4);
        color: rgb(var(--colour-text-primary));
        box-shadow: inset 0 0 0 2px rgb(var(--colour-accent-primary));
    }

    /* Theme options */
    .theme-options {
        display: grid;
        grid-template-columns: 1fr 1fr;
        gap: clamp(4px, 1vmin, 8px);
        margin-bottom: clamp(8px, 2vmin, 16px);
    }

    .theme-btn.active {
        background: rgba(var(--colour-bg-secondary), 0.85);
        color: rgb(var(--colour-text-primary));
        box-shadow: inset 0 0 0 2px rgb(var(--colour-accent-primary));
    }

    .mode-explanation {
        background: rgba(var(--colour-bg-primary), 0.2);
        border-radius: 6px;
        padding: 10px 12px;
        font-size: 0.75rem;
        color: rgba(var(--colour-text-primary), 0.78);
        line-height: 1.4;
    }

    /* Modal styles */
    .modal-overlay {
        position: fixed;
        top: 0;
        left: 0;
        right: 0;
        bottom: 0;
        background: rgba(var(--colour-shadow), calc(var(--colour-shadow-opacity) * 1.7));
        display: flex;
        align-items: center;
        justify-content: center;
        z-index: 1000;
        padding: clamp(16px, 4vmin, 32px);
        animation: fadeInOverlay 0.2s ease;
    }

    @keyframes fadeInOverlay {
        from { opacity: 0; }
        to { opacity: 1; }
    }

    .modal-content {
        background: var(--gradient-bg);
        border-radius: clamp(12px, 3vmin, 24px);
        padding: clamp(20px, 4vmin, 40px);
        max-width: 500px;
        width: 100%;
        max-height: 85vh;
        overflow-y: auto;
        position: relative;
        box-shadow: 0 20px 60px rgba(var(--colour-shadow), var(--colour-shadow-opacity));
        border: 1px solid rgba(var(--colour-border), 0.1);
        animation: slideUp 0.3s ease;
    }

    @keyframes slideUp {
        from { opacity: 0; transform: translateY(20px); }
        to { opacity: 1; transform: translateY(0); }
    }

    .about-modal h1 {
        color: rgb(var(--colour-accent-primary));
        font-size: clamp(1.5rem, calc(1.3rem + 1vmin), 2rem);
        margin-bottom: clamp(12px, 2vmin, 20px);
        text-align: center;
    }

    .about-tagline {
        color: rgb(var(--colour-accent-info));
        font-size: clamp(0.95rem, calc(0.85rem + 0.5vmin), 1.15rem);
        text-align: center;
        margin-bottom: clamp(8px, 1.5vmin, 16px);
        font-weight: 500;
    }

    .about-description {
        color: rgba(var(--colour-text-primary), 0.8);
        font-size: clamp(0.85rem, calc(0.75rem + 0.4vmin), 1rem);
        text-align: center;
        line-height: 1.5;
        margin-bottom: clamp(20px, 4vmin, 32px);
        padding-bottom: clamp(16px, 3vmin, 24px);
        border-bottom: 1px solid rgba(var(--colour-border), 0.2);
    }

    .about-section {
        margin-bottom: clamp(16px, 3vmin, 24px);
    }

    .about-section h3 {
        color: rgb(var(--colour-accent-warning));
        font-size: clamp(0.9rem, calc(0.8rem + 0.4vmin), 1.1rem);
        margin-bottom: clamp(6px, 1vmin, 10px);
    }

    .about-section p {
        color: rgba(var(--colour-text-primary), 0.82);
        font-size: clamp(0.8rem, calc(0.7rem + 0.35vmin), 0.95rem);
        line-height: 1.5;
        margin-bottom: clamp(4px, 0.8vmin, 8px);
    }

    .about-section a {
        color: rgb(var(--colour-accent-primary));
        text-decoration: none;
        transition: color 0.15s ease;
    }

    .about-section a:hover {
        color: rgb(var(--colour-accent-info));
        text-decoration: underline;
    }

    .about-section strong {
        color: rgb(var(--colour-accent-info));
    }

    .help-modal h1 {
        color: rgb(var(--colour-accent-primary));
        font-size: clamp(1.5rem, calc(1.3rem + 1vmin), 2rem);
        margin-bottom: clamp(12px, 2vmin, 20px);
        text-align: center;
    }

    .help-intro {
        color: rgba(var(--colour-text-primary), 0.8);
        font-size: clamp(0.85rem, calc(0.75rem + 0.4vmin), 1rem);
        text-align: center;
        line-height: 1.5;
        margin-bottom: clamp(20px, 4vmin, 32px);
        padding-bottom: clamp(16px, 3vmin, 24px);
        border-bottom: 1px solid rgba(var(--colour-border), 0.2);
    }

    .help-section {
        margin-bottom: clamp(20px, 4vmin, 32px);
    }

    .help-section h2 {
        color: rgb(var(--colour-accent-warning));
        font-size: clamp(1.1rem, calc(1rem + 0.5vmin), 1.4rem);
        margin-bottom: clamp(12px, 2vmin, 20px);
        margin-top: clamp(16px, 3vmin, 24px);
        border-bottom: 1px solid rgba(var(--colour-border), 0.2);
        padding-bottom: clamp(8px, 1.5vmin, 12px);
    }

    .help-section h2:first-of-type {
        margin-top: 0;
    }

    .help-section h3 {
        color: rgb(var(--colour-accent-info));
        font-size: clamp(0.95rem, calc(0.85rem + 0.4vmin), 1.15rem);
        margin-bottom: clamp(8px, 1.5vmin, 12px);
        margin-top: clamp(12px, 2vmin, 16px);
    }

    .help-section ul,
    .help-section ol,
    .help-section p {
        color: rgba(var(--colour-text-primary), 0.82);
        font-size: clamp(0.8rem, calc(0.7rem + 0.35vmin), 0.95rem);
        line-height: 1.6;
        margin-bottom: clamp(12px, 2vmin, 16px);
        padding-inline-start: clamp(20px, 4vmin, 30px);
    }

    .help-section li {
        margin-bottom: clamp(6px, 1vmin, 10px);
    }

    .help-section ul ul,
    .help-section ul ol,
    .help-section ol ul,
    .help-section ol ol {
        margin-top: clamp(6px, 1vmin, 10px);
        margin-bottom: clamp(6px, 1vmin, 10px);
    }

    .help-section strong {
        color: rgb(var(--colour-accent-info));
        font-weight: 600;
    }


    /* Completion modal styles */
    .completion-modal {
        max-width: 400px;
        text-align: center;
    }

    .completion-modal h1 {
        color: rgb(var(--colour-accent-success));
        font-size: clamp(1.5rem, calc(1.3rem + 1vmin), 2rem);
        margin-bottom: clamp(12px, 2vmin, 20px);
    }

    .completion-content p {
        color: rgba(var(--colour-text-primary), 0.8);
        font-size: clamp(0.9rem, calc(0.8rem + 0.4vmin), 1.1rem);
        margin-bottom: clamp(16px, 3vmin, 24px);
    }

    .completion-stats {
        display: flex;
        justify-content: center;
        gap: clamp(16px, 3vmin, 32px);
        margin-bottom: clamp(20px, 4vmin, 32px);
    }

    .completion-stats .stat {
        display: flex;
        flex-direction: column;
        align-items: center;
        gap: 4px;
    }

    .completion-stats .stat-icon {
        font-size: clamp(1.5rem, calc(1.2rem + 1vmin), 2rem);
    }

    .completion-stats .stat-label {
        font-size: clamp(0.65rem, calc(0.6rem + 0.3vmin), 0.8rem);
        color: rgba(var(--colour-text-primary), 0.78);
        text-transform: uppercase;
    }

    .completion-stats .stat-value {
        font-size: clamp(1rem, calc(0.9rem + 0.5vmin), 1.3rem);
        font-weight: 700;
        color: rgb(var(--colour-text-primary));
    }

    .completion-actions {
        display: flex;
        flex-wrap: wrap;
        justify-content: center;
        gap: clamp(8px, 2vmin, 16px);
    }

    .completion-actions button {
        padding: clamp(10px, 2vmin, 14px) clamp(20px, 4vmin, 32px);
        border: none;
        border-radius: clamp(6px, 1.5vmin, 10px);
        font-size: clamp(0.85rem, calc(0.75rem + 0.4vmin), 1rem);
        font-weight: 600;
        cursor: pointer;
        transition: all 0.2s ease;
    }

    .completion-actions .close-btn {
        background: rgba(var(--colour-bg-tertiary), 0.2);
        color: rgba(var(--colour-text-primary), 0.8);
    }

    .completion-actions .close-btn:hover {
        background: rgba(var(--colour-bg-tertiary), 0.3);
    }

    .completion-actions .next-btn {
        background: rgba(var(--colour-accent-success), 0.8);
        color: rgb(var(--colour-text-primary));
    }

    .completion-actions .next-btn:hover {
        background: rgb(var(--colour-accent-success));
    }

    /* Category header with toggle */
    .category-header {
        display: flex;
        flex-wrap: wrap;
        align-items: center;
        justify-content: space-between;
        gap: clamp(8px, 2vmin, 16px);
        margin-bottom: clamp(8px, 2vmin, 12px);
    }

    /* Hide completed toggle */
    .toggle-label {
        display: flex;
        align-items: center;
        gap: 8px;
        font-size: clamp(0.7rem, calc(0.65rem + 0.3vmin), 0.85rem);
        color: rgba(var(--colour-text-primary), 0.82);
        cursor: pointer;
        white-space: nowrap;
    }

    .toggle-checkbox {
        width: 16px;
        height: 16px;
        cursor: pointer;
        accent-color: rgb(var(--colour-accent-primary));
    }

    /* Completion stats in puzzle list */
    .completion-stats {
        font-size: clamp(0.65rem, calc(0.6rem + 0.25vmin), 0.75rem);
        color: rgba(var(--colour-text-primary), 0.78);
    }

    /* Delete button for saved games */
    .delete-btn {
        padding: clamp(4px, 1vmin, 8px) clamp(8px, 2vmin, 12px);
        border: none;
        border-radius: clamp(4px, 1vmin, 6px);
        font-size: clamp(0.7rem, calc(0.65rem + 0.3vmin), 0.85rem);
        cursor: pointer;
        background: rgba(var(--colour-accent-error), 0.2);
        color: rgb(var(--colour-accent-error));
        transition: all 0.15s ease;
    }

    .delete-btn:hover {
        background: rgba(var(--colour-accent-error), 0.4);
    }

    /* Empty message for custom puzzles */
    .empty-message {
        padding: clamp(16px, 3vmin, 24px);
        text-align: center;
        color: rgba(var(--colour-text-primary), 0.78);
        font-size: clamp(0.8rem, calc(0.75rem + 0.3vmin), 0.95rem);
        line-height: 1.5;
    }

    /* Version modal styles */
    .version-modal {
        max-width: 600px;
    }

    .version-modal h1 {
        color: rgb(var(--colour-accent-primary));
        font-size: clamp(1.5rem, calc(1.3rem + 1vmin), 2rem);
        margin-bottom: clamp(12px, 2vmin, 20px);
        text-align: center;
    }

    .changelog-content {
        color: rgba(var(--colour-text-primary), 0.85);
        font-size: clamp(0.85rem, calc(0.75rem + 0.4vmin), 1rem);
        line-height: 1.6;
        max-height: 60vh;
        overflow-y: auto;
        padding-inline-end: 8px;
    }

    .changelog-content h2.changelog-version {
        color: rgb(var(--colour-accent-info));
        font-size: clamp(1.1rem, calc(1rem + 0.5vmin), 1.3rem);
        margin-top: clamp(16px, 3vmin, 24px);
        margin-bottom: clamp(8px, 1.5vmin, 12px);
        padding-bottom: clamp(6px, 1vmin, 10px);
        border-bottom: 1px solid rgba(var(--colour-border), 0.2);
    }

    .changelog-content h2.changelog-version:first-child {
        margin-top: 0;
    }

    .changelog-content h3.changelog-section {
        color: rgb(var(--colour-accent-warning));
        font-size: clamp(0.95rem, calc(0.85rem + 0.4vmin), 1.1rem);
        margin-top: clamp(12px, 2vmin, 16px);
        margin-bottom: clamp(6px, 1vmin, 10px);
    }

    .changelog-content ul {
        margin: 0 0 clamp(8px, 1.5vmin, 12px) 0;
        padding-inline-start: clamp(16px, 3vmin, 24px);
    }

    .changelog-content li {
        margin-bottom: clamp(4px, 0.8vmin, 8px);
        color: rgba(var(--colour-text-primary), 0.8);
    }

    .changelog-content li.changelog-subitem {
        color: rgba(var(--colour-text-primary), 0.78);
        font-size: 0.95em;
        margin-left: 16px;
    }

    .changelog-content strong {
        color: rgb(var(--colour-accent-error));
    }

    .changelog-content del {
        color: rgba(var(--colour-text-primary), 0.4);
        text-decoration: line-through;
    }

    .changelog-content code {
        background: rgba(var(--colour-bg-primary), 0.5);
        padding: 2px 6px;
        border-radius: 4px;
        font-family: 'Monaco', 'Consolas', monospace;
        font-size: 0.9em;
    }

    .changelog-content p {
        margin-bottom: clamp(8px, 1.5vmin, 12px);
    }

    .version-actions {
        display: flex;
        justify-content: center;
        margin-top: clamp(16px, 3vmin, 24px);
        padding-top: clamp(12px, 2vmin, 16px);
        border-top: 1px solid rgba(var(--colour-border), 0.2);
    }

    .version-actions .close-btn {
        padding: clamp(10px, 2vmin, 14px) clamp(24px, 5vmin, 40px);
        border: none;
        border-radius: clamp(6px, 1.5vmin, 10px);
        font-size: clamp(0.9rem, calc(0.8rem + 0.4vmin), 1.05rem);
        font-weight: 600;
        cursor: pointer;
        background: rgb(var(--colour-accent-info));
        color: rgb(var(--colour-accent-info-text));
        transition: all 0.2s ease;
    }

    .version-actions .close-btn:hover {
        background: rgb(var(--colour-accent-info));
    }

    /* Button Help Modal Styles */
    .button-help-modal {
        max-width: 550px;
    }

    .button-help-modal h1 {
        color: rgb(var(--colour-accent-primary));
        font-size: clamp(1.3rem, calc(1.1rem + 1vmin), 1.8rem);
        margin-bottom: clamp(12px, 2vmin, 20px);
        text-align: center;
    }

    .button-help-modal .help-section {
        margin-bottom: clamp(16px, 3vmin, 24px);
    }

    .button-help-modal .help-section h2 {
        color: rgb(var(--colour-accent-warning));
        font-size: clamp(0.9rem, calc(0.8rem + 0.4vmin), 1.1rem);
        margin-bottom: clamp(10px, 1.5vmin, 14px);
        padding-bottom: clamp(6px, 1vmin, 10px);
        border-bottom: 1px solid rgba(var(--colour-border), 0.2);
    }

    .button-help-grid {
        display: flex;
        flex-direction: column;
        gap: clamp(8px, 1.5vmin, 12px);
    }

    .button-help-item {
        display: flex;
        align-items: flex-start;
        gap: clamp(10px, 2vmin, 16px);
        padding: clamp(8px, 1.5vmin, 12px);
        background: rgba(var(--colour-bg-tertiary), 0.15);
        border-radius: clamp(6px, 1vmin, 10px);
        transition: all 0.15s ease;
    }

    .button-help-item:hover {
        background: rgba(var(--colour-bg-tertiary), 0.25);
    }

    .button-help-icon {
        flex-shrink: 0;
        min-width: clamp(36px, 7vmin, 50px);
        height: clamp(28px, 5vmin, 36px);
        display: flex;
        align-items: center;
        justify-content: center;
        font-size: clamp(0.85rem, calc(0.75rem + 0.5vmin), 1.1rem);
        border-radius: clamp(4px, 0.8vmin, 6px);
        background: rgba(var(--colour-bg-tertiary), 0.3);
        color: rgb(var(--colour-text-primary));
    }

    .button-help-icon.badge {
        padding: clamp(4px, 0.8vmin, 6px) clamp(6px, 1.2vmin, 10px);
        font-size: clamp(0.65rem, calc(0.6rem + 0.35vmin), 0.8rem);
        font-weight: 600;
        min-width: auto;
    }

    .button-help-icon.btn-preview {
        background: rgba(var(--colour-accent-desat), 0.2);
        padding: clamp(4px, 0.8vmin, 8px) clamp(8px, 1.5vmin, 12px);
        min-width: auto;
    }

    .button-help-icon.btn-preview.clr {
        background: rgba(var(--colour-accent-primary), 0.2);
        color: rgb(var(--colour-accent-primary));
        font-size: clamp(0.55rem, calc(0.5rem + 0.3vmin), 0.7rem);
    }

    .button-help-icon.btn-preview.clr-other {
        background: rgba(var(--colour-accent-warning), 0.2);
        color: rgb(var(--colour-accent-warning));
        font-size: clamp(0.6rem, calc(0.55rem + 0.3vmin), 0.75rem);
    }

    .button-help-icon.number-pad-preview {
        display: flex;
        gap: 2px;
        padding: clamp(4px, 0.8vmin, 8px);
        min-width: auto;
    }

    .button-help-icon.number-pad-preview .num {
        background: rgba(var(--colour-accent-desat), 0.15);
        padding: 2px 4px;
        border-radius: 3px;
        font-size: clamp(0.55rem, calc(0.5rem + 0.25vmin), 0.7rem);
    }

    .button-help-icon.number-pad-preview .num.dots {
        background: transparent;
        padding: 2px 2px;
    }

    .button-help-content {
        flex: 1;
        min-width: 0;
    }

    .button-help-name {
        font-weight: 600;
        color: rgb(var(--colour-text-primary));
        font-size: clamp(0.75rem, calc(0.7rem + 0.35vmin), 0.9rem);
        margin-bottom: 2px;
    }

    .button-help-desc {
        color: rgba(var(--colour-text-primary), 0.82);
        font-size: clamp(0.65rem, calc(0.6rem + 0.3vmin), 0.8rem);
        line-height: 1.4;
    }

    .button-help-modal .link-section {
        text-align: center;
        padding: clamp(10px, 2vmin, 16px);
        background: rgba(var(--colour-bg-tertiary), 0.1);
        border-radius: clamp(6px, 1vmin, 10px);
    }

    .button-help-modal .help-link-text {
        color: rgba(var(--colour-text-primary), 0.82);
        font-size: clamp(0.75rem, calc(0.7rem + 0.35vmin), 0.9rem);
        margin: 0;
    }

    .button-help-modal .help-link {
        color: rgb(var(--colour-accent-info));
        cursor: pointer;
        font-weight: 600;
        transition: all 0.15s ease;
        text-decoration: none;
    }

    .button-help-modal .help-link:hover {
        text-decoration: underline;
        color: rgb(var(--colour-accent-primary));
    }

    .button-help-actions {
        display: flex;
        justify-content: center;
        margin-top: clamp(16px, 3vmin, 24px);
        padding-top: clamp(12px, 2vmin, 16px);
        border-top: 1px solid rgba(var(--colour-border), 0.2);
    }

    .button-help-actions .close-btn {
        padding: clamp(10px, 2vmin, 14px) clamp(24px, 5vmin, 40px);
        border: none;
        border-radius: clamp(6px, 1.5vmin, 10px);
        font-size: clamp(0.9rem, calc(0.8rem + 0.4vmin), 1.05rem);
        font-weight: 600;
        cursor: pointer;
        background: rgba(var(--colour-accent-info), 0.8);
        color: rgb(var(--colour-text-primary));
        transition: all 0.2s ease;
    }

    .button-help-actions .close-btn:hover {
        background: rgb(var(--colour-accent-info));
    }

    /* Release history: quiet surfaces, clear chronology, one scrolling region. */
    .version-modal { width: min(720px, calc(100vw - 24px)); max-width: 720px; max-height: 90dvh; display: flex; flex-direction: column; overflow: hidden; background: rgb(var(--colour-bg-primary)); }
    .changelog-content { scrollbar-color: rgba(var(--colour-text-primary), .4) transparent; scrollbar-width: thin; min-height: 0; max-height: min(62vh, 680px); overflow-y: auto; padding: 2px 8px 8px 0; }
    .version-modal > h1, .version-modal .version-actions { flex-shrink: 0; }
    .release-card { border: 1px solid rgba(var(--colour-border), .4); border-radius: 14px; margin: 0 0 12px; background: rgba(var(--colour-bg-secondary), .6); }
    .release-card header, .release-card summary { display: flex; flex-wrap: wrap; align-items: center; gap: 10px 16px; padding: 16px 20px; }
    .release-card summary { cursor: pointer; }
    .release-card summary::before { content: "+"; font-weight: 600; }
    .release-card[open] summary::before { content: "−"; }
    .release-version { font-size: 1.15rem; font-weight: 700; color: rgb(var(--colour-text-primary)); }
    .release-card time { font-size: .85rem; color: rgba(var(--colour-text-primary), 0.82); }
    .release-badge { margin-inline-start: auto; font-size: .75rem; font-weight: 600; border: 1px solid currentColor; border-radius: 20px; padding: 2px 9px; color: rgb(var(--colour-accent-primary)); }
    .latest-release { border-color: rgba(var(--colour-accent-primary), .55); }
    .release-body { padding: 0 20px 14px; }
    .release-body h3 { margin: 12px 0 8px; font-size: .95rem; color: rgb(var(--colour-text-primary)); }
    .changelog-content strong { color: rgb(var(--colour-text-primary)); font-weight: 600; }
    .changelog-content ul { padding-inline-start: 20px; }
    .changelog-content li > ul { margin-top: 6px; }
    .changelog-content a { color: rgb(var(--colour-accent-primary)); text-decoration: underline; }
    .changelog-content a, .changelog-content code, .changelog-content p { overflow-wrap: anywhere; }
    .release-card summary:focus-visible { outline: 2px solid rgb(var(--colour-accent-primary)); outline-offset: 3px; border-radius: 14px; }
    @media (max-width: 400px) { .release-card header, .release-card summary { padding: 12px; gap: 8px; } .release-body { padding: 0 12px 12px; } }
    .storage-warning { position: fixed; bottom: 12px; left: 12px; right: 12px; padding: 12px; z-index: 2000; border: 2px solid rgb(var(--colour-accent-warning)); border-radius: 8px; background: rgb(var(--colour-bg-primary)); color: rgb(var(--colour-text-primary)); }
""".trimIndent() + GAME_STYLES
