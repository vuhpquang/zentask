import AppKit
import SwiftUI

/// ZenTask design tokens: spacing on a 2/4/8 scale, radii, sizes. Views use these, never literals.
enum Theme {
    enum Space {
        static let xxs: CGFloat = 2
        static let xs: CGFloat = 4
        static let s: CGFloat = 8
        static let m: CGFloat = 12
        static let l: CGFloat = 16
        static let xl: CGFloat = 24
        static let xxl: CGFloat = 32
    }

    enum Radius {
        static let card: CGFloat = 16
        static let chartBar: CGFloat = 3
        static let tile: CGFloat = 10
        static let sidebarRow: CGFloat = 8
    }

    /** Priority colours (ZenTask's own, `Palette`): resolve per appearance. */
    enum PriorityColor {
        static func nsColor(_ priority: Int32) -> NSColor {
            priority == 0 ? .secondaryLabelColor : NSColor(Palette.priority(priority))
        }

        static func color(_ priority: Int32) -> Color { Palette.priority(priority) }
    }

    /** Captioned cards (Today, Habits, Lists): white surface, 1 pt edge, radius 12. */
    enum Card {
        static let radius: CGFloat = 12
        static let border: CGFloat = 1
        /// The accent outline of a selected card, tile or field. Whole points, see `Habits.ring`.
        static let selected: CGFloat = 2
        static let rowHeight: CGFloat = 34
        static let rowPadding: CGFloat = 14
        /** Caption above a card ("SCHEDULE"). */
        static let captionTracking: CGFloat = 0.6
        static let captionGap: CGFloat = 6
        static let captionHeight: CGFloat = 22
        /** Space between captioned sections. */
        static let sectionGap: CGFloat = 22
    }

    /** Today's timeline column (wide windows). */
    enum Timeline {
        static let width: CGFloat = 360
        static let hourHeight: CGFloat = 64
        static let gutter: CGFloat = 44
        /// A block with nothing beside it, and what a dragged row turns into.
        static let blockWidth: CGFloat = width - gutter - Space.l * 2
        static let firstHour = 6
        static let allDayHeight: CGFloat = 24
        static let compact: CGFloat = 34
        static let ringScale: CGFloat = 0.8
        static let wash: Double = 0.4
        /// Today's own content needs at least this much before the timeline joins it.
        static let mainMin: CGFloat = 640
        /// The ✓ of a suggested block, and the ✕ / ✓ hit size.
        static let accept: CGFloat = 24
        static let acceptIcon: CGFloat = 11
        static let dash: [CGFloat] = [4, 3]
        static let footerHeight: CGFloat = 56
        /// Hours bar in Settings → Timeline.
        static let hoursBar: CGFloat = 110
        static let hoursBarHeight: CGFloat = 8
        static let dayButton: CGFloat = 28
    }

    /** Handles on a block's edges (calendar and timeline). */
    enum SpanEdit {
        static let pillWidth: CGFloat = 24
        static let pillHeight: CGFloat = 6
        static let pillEdge: CGFloat = 1
        static let hit: CGFloat = 10
        static let slop: CGFloat = 5
        static let labelHeight: CGFloat = 20
        static let dash: [CGFloat] = [4, 3]
    }

    enum Toast {
        static let height: CGFloat = 40
        static let seconds: Double = 6
    }

    /** Progress: streak, week, daily goal, completed per day (spec 2026-12-19-progress). */
    enum Progress {
        static let flameSmall: CGFloat = 34
        static let flameBig: CGFloat = 52
        static let flameRecord: CGFloat = 64
        static let bigNumber: CGFloat = 56
        static let weekDot: CGFloat = 28
        static let goalRing: CGFloat = 34
        static let ringWidth: CGFloat = 4
        static let pickerHeight: CGFloat = 26
        static let barsHeight: CGFloat = 64
        static let barsHeightBig: CGFloat = 120
        static let barGap: CGFloat = 2
        static let barRadius: CGFloat = 2
        static let barMin: CGFloat = 6
        static let barEmpty: CGFloat = 2
        static let comingUp = 4
        static let monthCell: CGFloat = 36
        /// Accent opacity of the busiest day in the month grid.
        static let heat: Double = 0.45
        static let sheetWidth: CGFloat = 720
        static let sheetHeight: CGFloat = 760
        static let recordWidth: CGFloat = 340
        /// UserDefaults: the day (yyyyMMdd) the "New record" card was last shown.
        static let celebratedKey = "progress.celebrated"
    }

    /** Plain icon buttons in headers and toolbars. */
    enum IconButton {
        static let size: CGFloat = 30
        static let icon: CGFloat = 15
        static let radius: CGFloat = 7
        static let hover: Double = 0.7
    }

    /** The accent "+" button in area headers. */
    enum AddButton {
        static let size: CGFloat = 32
        static let radius: CGFloat = 8
        static let icon: CGFloat = 15
    }

    /** The Today area (spec 2026-12-19 §3). */
    enum Today {
        static let maxWidth: CGFloat = 960
        static let habitCardMin: CGFloat = 220
        static let habitRing: CGFloat = 26
        static let habitIcon: CGFloat = 32
        static let timeColumn: CGFloat = 48
        static let bar: CGFloat = 3
        static let barHeight: CGFloat = 18
        static let detailWidth: CGFloat = 360
        static let ringSize: CGFloat = 16
        /** Done today rows before "and N more". */
        static let doneShown = 6
        /** UserDefaults: show today's habits at the top (Settings → Habits). */
        static let showHabitsKey = "today.showHabits"
        /** UserDefaults: the list Suggestions shows ("" = all). */
        /// Lists to suggest from (popover).
        static let listsPopover: CGFloat = 220
        static let suggestionListKey = "today.suggestionList"
        static let chipHeight: CGFloat = 26
    }

    enum Detail {
        /** Notes editor: about three lines before it grows. */
        static let notesMinHeight: CGFloat = 60
        static let chipHeight: CGFloat = 30
        static let cardRadius: CGFloat = 12
        static let cardPadding: CGFloat = 14
        static let maxWidth: CGFloat = 640
        static let datePopoverWidth: CGFloat = 320
        /** The date popover's fields scroll above this height; its buttons stay put (the screen's Dock and menu bar). */
        static let datePopoverMaxHeight: CGFloat = 420
        /** What the popover needs besides its scrolling fields: buttons, padding, arrow, the screen's edges. */
        static let datePopoverChrome: CGFloat = 200
        /** Day cell in the date popover's month grid. */
        static let pickerDay: CGFloat = 32
        /// Icon + value rows (date, reminder, repeat, list, priority, tags).
        static let rowHeight: CGFloat = 32
        static let rowIcon: CGFloat = 20
        static let swatch: CGFloat = 10
        static let swatchRadius: CGFloat = 2
    }

    enum Calendar {
        static let hourHeight: CGFloat = 52
        static let minHourHeight: CGFloat = 28
        static let maxHourHeight: CGFloat = 160
        static let modeMenuWidth: CGFloat = 130
        static let modePickerWidth: CGFloat = 300
        static let dot: CGFloat = 7
        static let popoverWidth: CGFloat = 300
        static let labelNudge: CGFloat = 7
        static let yearCell: CGFloat = 22
        static let timeGutter: CGFloat = 56
        static let allDayMin: CGFloat = 30
        static let panelWidth: CGFloat = 280
        static let eventRadius: CGFloat = 6
        static let eventFill: Double = 0.22
        static let monthCellMin: CGFloat = 96
        static let monthItems = 4
        static let headerHeight: CGFloat = 44
        static let snapMinutes = 15
        static let sideBarWidth: CGFloat = 280
        static let filtersHeight: CGFloat = 460
        static let habitRing: CGFloat = 22
        static let habitIcon: CGFloat = 24
        static let weekNumber: CGFloat = 26
        /// Length of a dropped task's block (matches CalendarQueries.TASK_MINUTES).
        static let taskMinutes = 30
        static let ghostMin: CGFloat = 20
        static let miniDay: CGFloat = 24
        static let miniDot: CGFloat = 4
        static let lunarSize: CGFloat = 8
        static let optionsHeight: CGFloat = 640
        static let swatch: CGFloat = 18
        static let stylePreview: CGFloat = 130
        /// Modern blocks: a tint with a coloured edge. Classic blocks are a solid `Tone`.
        static let modernFill: Double = 0.2
        /// Blocks shorter than this show title and time on one line.
        static let compactBlock: CGFloat = 34
        /// Space between stacked blocks, so neighbours of the same colour stay apart.
        static let blockGap: CGFloat = 2
        static let minBlock: CGFloat = 16
        /// Narrower blocks keep the title on one line.
        static let wrapWidth: CGFloat = 110
        /// Narrower blocks drop the kind icon so the title has room.
        static let iconMinWidth: CGFloat = 80
        static let labelRoom: CGFloat = 10
        /// A compact block keeps its time only if the title still gets this much room.
        static let minTitle: CGFloat = 44
        static let heatMin: Double = 0.15
        static let heatStep: Double = 0.12
        static let heatRadius: CGFloat = 5
        static let fixedColors = ["#E39A52", "#9DBA4C", "#6CBF7A", "#4FB3A6", "#5F8FE0", "#9479E0", "#DD78A8", "#D98D8F"]
        /// Focus sessions on the calendar.
        static let focusColor = "#8D90DE"
        /// Renewals on the calendar; what is late takes the overdue colour.
        static let subColor = "#3C9C90"
        /// Working hours shown when the calendar opens (Settings → Calendars).
        static let workStartKey = "calendar.workStart"
        static let workEndKey = "calendar.workEnd"
        static let workStart = 8
        static let workEnd = 21
    }

    /// How `Tone` calms a content colour: each step keeps the hue, scales the saturation (capped) and sets the
    /// brightness, so blocks of different colours sit at one lightness. Light: pastel fills, deep ink. Dark: muted
    /// fills, pale ink.
    enum Tone {
        struct Step {
            let saturation: CGFloat
            let maxSaturation: CGFloat
            let brightness: CGFloat
            /// Brightness for a grey (no-priority task, white countdown): a grey at the colours' brightness reads as
            /// white, so neutrals sit lower to look as grey as the colours look coloured.
            var neutralBrightness: CGFloat? = nil
        }

        /// Below this saturation a colour counts as a grey.
        static let neutralSaturation: CGFloat = 0.12

        struct Levels {
            let fill: Step
            let fillStrong: Step
            let ink: Step
        }

        static let light = Levels(fill: Step(saturation: 0.5, maxSaturation: 0.45, brightness: 0.91, neutralBrightness: 0.84),
                                  fillStrong: Step(saturation: 0.65, maxSaturation: 0.58, brightness: 0.86, neutralBrightness: 0.78),
                                  ink: Step(saturation: 1, maxSaturation: 0.75, brightness: 0.32))
        static let dark = Levels(fill: Step(saturation: 0.5, maxSaturation: 0.42, brightness: 0.34),
                              fillStrong: Step(saturation: 0.6, maxSaturation: 0.5, brightness: 0.42),
                              ink: Step(saturation: 0.35, maxSaturation: 0.3, brightness: 0.96))
        /// Calendar blocks and Today bars (round 4): a pale tinted fill, a stronger left bar, deep ink.
        static let blockLight = Levels(fill: Step(saturation: 0.15, maxSaturation: 0.14, brightness: 0.97, neutralBrightness: 0.94),
                                       fillStrong: Step(saturation: 0.75, maxSaturation: 0.5, brightness: 0.85, neutralBrightness: 0.72),
                                       ink: Step(saturation: 1, maxSaturation: 0.7, brightness: 0.43, neutralBrightness: 0.3))
        static let blockDark = Levels(fill: Step(saturation: 0.6, maxSaturation: 0.45, brightness: 0.32, neutralBrightness: 0.28),
                                      fillStrong: Step(saturation: 0.6, maxSaturation: 0.5, brightness: 0.75),
                                      ink: Step(saturation: 0.25, maxSaturation: 0.25, brightness: 0.95))
        /// Width of a block's left bar.
        static let blockBar: CGFloat = 3
        /// Circles and capsules on a toned card: the ink at this opacity.
        static let wash: Double = 0.1
        /// Hairline around a toned card, so a pale one still has an edge.
        static let edge: Double = 0.08
    }

    enum Opacity {
        static let field: Double = 0.6
        static let chip: Double = 0.15
        static let pill: Double = 0.18
        static let card: Double = 0.5
        /// How much white a themed card mixes into the background: dark themes, light themes.
        static let cardLift: Double = 0.12
        static let cardLight: Double = 0.7
        static let chipFill: Double = 0.14
        /// Archived habits and countdowns.
        static let archived: Double = 0.7
        /// A partly logged day in the habit month map.
        static let partial: Double = 0.28
        /// Dims the window behind the search overlay.
        static let scrim: Double = 0.25
        /// Tint behind an Eisenhower quadrant.
        static let matrixFill: Double = 0.06
        /// Circle behind a habit's icon.
        static let iconFill: Double = 0.22
    }

    enum Row {
        static let checkbox: CGFloat = 19
        static let verticalPadding: CGFloat = 7
        static let metaSpacing: CGFloat = 3
        static let indent: CGFloat = 24
        static let pillRadius: CGFloat = 6
    }

    /** Task sidebar rows: the themed selection highlight reaches this far past the row's content. */
    enum Sidebar {
        static let selectionInsetV: CGFloat = 4
        static let selectionInsetH: CGFloat = 6
    }

    /** The always-visible icon rail on the left of the window (spec §11). */
    enum Rail {
        /// Wide enough for the window's traffic lights (16 pt buttons ending ~70 pt in on macOS 26, in every app: TickTick's rail is ~78 pt too), so the green one doesn't
        /// cross the rail's edge into the sidebar.
        static let width: CGFloat = 78
        static let hit: CGFloat = 44
        static let icon: CGFloat = 19
        static let radius: CGFloat = 10
        /// A main area's pill (icon + label).
        static let itemWidth: CGFloat = 60
        /// Tools at the bottom (icon only).
        static let toolIcon: CGFloat = 17
        static let toolHit: CGFloat = 34
        static let toolRadius: CGFloat = 8
        static let dividerWidth: CGFloat = 28
        /// Clears the window's traffic lights.
        static let topInset: CGFloat = 52
    }

    /** Task list chrome (header, picker, groups) shared by the main list and the panels. */
    enum List {
        static let headerButton: CGFloat = 30
        static let pickerWidth: CGFloat = 260
        static let pickerHeight: CGFloat = 520
        static let pickerRow: CGFloat = 32
        static let pickerIcon: CGFloat = 20
        static let barWidth: CGFloat = 3
        static let glyphSwatch: CGFloat = 14
        static let foldAnimation: Animation = .snappy(duration: 0.28)
    }

    /** Places sheet (location reminders). */
    enum Places {
        static let width: CGFloat = 560
        static let height: CGFloat = 640
        static let mapHeight: CGFloat = 260
        static let radiusLabel: CGFloat = 110
    }

    /** Task detail → Attachments. */
    enum Attach {
        static let tile: CGFloat = 96
        static let radius: CGFloat = 10
    }

    /** Sidebar → Statistics. */
    enum Stats {
        static let chartHeight: CGFloat = 180
        static let listName: CGFloat = 120
        static let listBar: CGFloat = 14
    }

    /** The menu bar item and its panel (canvas DdyQ7dRNXHXNsNh1E8258n, page ZenTask: A list, B timeline). */
    enum MenuBar {
        static let icon: CGFloat = 18
        static let countFont: CGFloat = 13
        static let width: CGFloat = 340
        static let padding: CGFloat = 12
        static let gap: CGFloat = 10
        static let inner: CGFloat = width - padding * 2
        // Header
        static let title: CGFloat = 20
        static let ring: CGFloat = 28
        static let ringWidth: CGFloat = 4
        // Add bar
        static let addHeight: CGFloat = 40
        static let addButton: CGFloat = 30
        static let addIcon: CGFloat = 14
        // List
        static let row: CGFloat = 36
        static let caption: CGFloat = 24
        static let clearRow: CGFloat = 44
        static let check: CGFloat = 19
        static let pillPadding: CGFloat = 8
        /** The list and the timeline hug what they show up to here, then scroll. */
        static let listHeight: CGFloat = 356
        static let fade: CGFloat = 36
        static let maxRows = 60
        // Habits
        static let habit: CGFloat = 40
        static let habitTile: CGFloat = 29
        /** Up to here habits are tiles with names. */
        static let habitTiles = 3
        static let habitInTile: CGFloat = 36
        static let habitRing: CGFloat = 2.5
        static let habitsPerRow = 6
        static let habitRows = 3
        // Footer
        static let appIcon: CGFloat = 22
        // Timeline
        static let chip: CGFloat = 30
        static let chipGap: CGFloat = 6
        static let chipCheck: CGFloat = 16
        static let chipsShown = 4
        /** Unfolded chips scroll from here on, the day's line below them on its own. */
        static let chipsHeight: CGFloat = 210
        static let lineHeight: CGFloat = 270
        static let gutter: CGFloat = 44
        static let rail: CGFloat = 24
        static let railLine: CGFloat = 2
        static let dot: CGFloat = 10
        static let dotHalo: CGFloat = 3
        static let block: CGFloat = 34
        static let blockGap: CGFloat = 8
        static let blockRadius: CGFloat = 9
        static let blockCheck: CGFloat = 17
        static let free: CGFloat = 26
        static let nowLine: CGFloat = 18
        /** How much of its colour a block shows over the card, and one that is over. */
        static let washLight: Double = 0.16
        static let washDark: Double = 0.22
        static let past: Double = 0.6
        /** Placeholder and free hours: quieter than secondary text, still 4.5:1. */
        static let quiet: Double = 0.85
        /** UserDefaults: show the item, its look, the number beside it; the panel's layout and habits. */
        static let showKey = "menubar.show"
        static let iconKey = "menubar.icon"
        static let countKey = "menubar.count"
        static let layoutKey = "menubar.layout"
        static let habitsKey = "menubar.habits"
    }

    /** "Plan my day" sheet. */
    enum PlanDay {
        static let width: CGFloat = 520
        static let height: CGFloat = 560
    }

    /** Animation curves (always used through `Motion`, which turns them off with Reduce Motion). */
    enum Anim {
        /** Rows moving in, out or around a list. */
        static let rows: Animation = .snappy(duration: 0.25)
        /** Content swapped in place (another list, area, calendar view, task). */
        static let fade: Animation = .easeInOut(duration: 0.18)
        /** A check mark or ring filling. */
        static let pop: Animation = .spring(response: 0.3, dampingFraction: 0.65)
        /** How long a completed row stays checked before it leaves the list. */
        static let completeDelay: Duration = .milliseconds(350)
    }

    /** The new-task card. */
    enum Composer {
        static let width: CGFloat = 560
        static let suggestionWidth: CGFloat = 260
        static let suggestionOffset: CGFloat = 32
        static let tileHeight: CGFloat = 46
        /// When is wider than the other tiles: "Tomorrow 09:00".
        static let whenTile: CGFloat = 164
        static let tileIcon: CGFloat = 18
        static let footerHeight: CGFloat = 52
        static let whenWidth: CGFloat = 300
        /// The calendar's quick editor: room for a title and a few lines of notes.
        static let editorWidth: CGFloat = 440
        static let editorBodyHeight: CGFloat = 150
        /// Wash behind recognised words (dates, !priority, ~list, #tag).
        static let tokenWash: Double = 0.18
        static let maxSuggestions = 8
    }

    /** Kanban and Timeline views. */
    enum Board {
        static let columnWidth: CGFloat = 280
        static let dayWidth: CGFloat = 40
        static let rowHeight: CGFloat = 30
        static let barHeight: CGFloat = 24
        /// Bars at least this many days long show their title inside.
        static let titleInsideDays = 4
    }

    /** Focus timer. */
    enum Focus {
        static let dial: CGFloat = 300
        static let ring: CGFloat = 10
        static let clock: CGFloat = 64
        static let button: CGFloat = 120
        static let historyWidth: CGFloat = 400
        static let headerBalance: CGFloat = 60
        static let gradient = LinearGradient(colors: [Color(red: 0.36, green: 0.37, blue: 0.91), Color(red: 0.55, green: 0.36, blue: 0.96)], startPoint: .leading, endPoint: .trailing)
    }

    /** Search overlay. */
    enum Search {
        static let width: CGFloat = 560
        static let emptyHeight: CGFloat = 220
        static let resultsHeight: CGFloat = 420
        static let maxTasks = 50
        static let maxSubs = 8
        static let topInset: CGFloat = 90
    }

    /** Side panels (calendar beside the tasks, task list beside the calendar). */
    enum Panel {
        static let calendarWidth: CGFloat = 340
        static let tasksWidth: CGFloat = 320
        static let agendaDay: CGFloat = 34
        static let agendaTime: CGFloat = 48
        static let agendaDot: CGFloat = 9
        static let agendaBar: CGFloat = 3
    }

    /** Drawings from `art/habits` (icons, rewards, badges), as shares of their tile. */
    enum Drawn {
        static let tileRadius: CGFloat = 0.28
        static let glyph: CGFloat = 0.74
        /** On a round tile inside a ring. */
        static let roundGlyph: CGFloat = 0.68
        static let emoji: CGFloat = 0.5
        static let rewardRadius: CGFloat = 0.26
        static let rewardGlyph: CGFloat = 0.62
        static let rewardEdge: Double = 0.33
        /** Line icons drawn here, next to SF Symbols of the same size. */
        static let lineBox: CGFloat = 1.25
        static let lineWidth: CGFloat = 0.1
        /** On the badge's own 96 × 102 grid. */
        static let badgeNumber: CGFloat = 14.5
        static let badgeNumberAt = CGPoint(x: 48, y: 87)
    }

    /** Rewards: quests, store, badges. */
    enum Rewards {
        static let pillHeight: CGFloat = 40
        static let pillIcon: CGFloat = 22
        static let quest: CGFloat = 48
        static let itemMin: CGFloat = 180
        static let itemHeight: CGFloat = 174
        static let tile: CGFloat = 76
        static let priceCoin: CGFloat = 14
        static let fill: Double = 0.35
        static let undoSeconds: Double = 8
        static let badge: CGFloat = 78
        static let shelfItem: CGFloat = 118
        static let badgesWidth: CGFloat = 860
        static let editorWidth: CGFloat = 700
        static let previewWidth: CGFloat = 190
        static let previewTile: CGFloat = 112
        static let iconCell: CGFloat = 50
        static let iconSize: CGFloat = 34
        /// Two rows and a half: the cut row says there is more below.
        static let iconsHeight: CGFloat = 172
        static let priceField: CGFloat = 72
    }

    /** Week and month review. */
    enum Review {
        static let maxWidth: CGFloat = 1000
        static let rangeWidth: CGFloat = 116
        static let heroGap: CGFloat = 32
        static let ring: CGFloat = 146
        static let ringWidth: CGFloat = 15
        static let percent: CGFloat = 40
        static let percentSign: CGFloat = 22
        static let day: CGFloat = 50
        static let dayWidth: CGFloat = 5
        static let flame: CGFloat = 30
        static let barHeight: CGFloat = 78
        static let tile: CGFloat = 84
        static let tileArt: CGFloat = 46
        static let number: CGFloat = 30
        static let row: CGFloat = 37
        static let dayColumn: CGFloat = 42
        static let valueWidth: CGFloat = 50
        static let mark: CGFloat = 22
        static let markCheck: CGFloat = 10
        static let markDash: CGFloat = 8
        static let calendarWidth: CGFloat = 372
        static let cell: CGFloat = 41
        static let cellGap: CGFloat = 5
        static let cellFlame: CGFloat = 22
        static let barWidth: CGFloat = 128
        static let bar: CGFloat = 10
        static let badge: CGFloat = 58
        /** A day's green in the month map, by how much of it was done. */
        static func shade(_ share: Double) -> Double { share >= 0.85 ? 0.5 : share >= 0.7 ? 0.34 : share >= 0.5 ? 0.2 : 0.09 }
    }

    /** Habits area (spec 2026-12-28-habits-overhaul): List, Day and Gallery. */
    enum Habits {
        /** Window edge of the three views, and the gap between the Day view's rows. */
        static let edge: CGFloat = 28
        static let boardGap: CGFloat = 18
        // Header
        static let pillHeight: CGFloat = 32
        static let coin: CGFloat = 16
        static let coinGap: CGFloat = 6
        static let bonusHeight: CGFloat = 24
        static let bonusCoin: CGFloat = 12
        static let segmentHeight: CGFloat = 28
        static let segmentRadius: CGFloat = 7
        static let segmentIcon: CGFloat = 13
        /** Coloured buttons in rows and cards (Run, I slipped, + 5 min). */
        static let buttonHeight: CGFloat = 30
        static let primaryHeight: CGFloat = 32
        static let buttonRadius: CGFloat = 8
        // List
        static let listMin: CGFloat = 480
        static let detailWidth: CGFloat = 410
        static let detailMin: CGFloat = 350
        /// What the views want before the details get wider than their minimum.
        static let boardWidth: CGFloat = 820
        static let rowHeight: CGFloat = 50
        static let check: CGFloat = 28
        static let checkBig: CGFloat = 30
        static let checkGlyph: CGFloat = 0.45
        static let plusGlyph: CGFloat = 0.38
        static let dashShare: CGFloat = 0.4
        static let rowIcon: CGFloat = 32
        static let rowTrailing: CGFloat = 9
        static let captionIcon: CGFloat = 13
        static let terminalIcon: CGFloat = 17
        static let numberShrink: CGFloat = 0.6
        static let barMin: Double = 0.04
        static let dot: CGFloat = 20
        static let dotColumn: CGFloat = 32
        /** Quit and limit days are squares: a different thing from a check. */
        static let dotRadius: CGFloat = 6
        static let bar: CGFloat = 120
        static let barHeight: CGFloat = 6
        static let dueWidth: CGFloat = 64
        /// Circles and dashes only: on a 1x screen a rounded rectangle's straight edges drop the half point and its corners don't.
        static let ring: CGFloat = 1.5
        static let ringStrong: CGFloat = 2
        static let ringMissed: CGFloat = 2.5
        static let progressRing: CGFloat = 3
        // Detail
        static let heroRing: CGFloat = 54
        static let levelRing: CGFloat = 46
        static let levelWidth: CGFloat = 3
        static let levelInset: CGFloat = 6
        static let levelTag: CGFloat = 18
        static let levelTagX: CGFloat = 5
        static let levelTagY: CGFloat = 4
        static let bigNumber: CGFloat = 48
        static let countdown: CGFloat = 26
        static let factHeight: CGFloat = 32
        static let factIcon: CGFloat = 14
        static let factIconBox: CGFloat = 18
        static let logLines = 4
        static let chartHeight: CGFloat = 120
        static let chartPoints = 60
        static let chartPad: Double = 0.15
        static let monthCell: CGFloat = 32
        static let monthGap: CGFloat = 4
        static let monthRadius: CGFloat = 7
        static let amountField: CGFloat = 80
        // Day
        static let stripHeight: CGFloat = 56
        static let stripMin: CGFloat = 280
        static let stripIcon: CGFloat = 34
        static let columnRadius: CGFloat = 14
        static let columnHeader: CGFloat = 68
        static let columnIcon: CGFloat = 24
        /// Narrower columns get compact cards.
        static let columnMin: CGFloat = 240
        static let narrowIcon: CGFloat = 28
        static let cardHeight: CGFloat = 62
        static let cardIcon: CGFloat = 36
        static let momentHeight: CGFloat = 34
        static let momentIcon: CGFloat = 26
        static let linkWidth: CGFloat = 3
        static let linkHeight: CGFloat = 17
        static let linkX: CGFloat = 32
        static let linkOpacity: Double = 0.3
        static let linkButton: CGFloat = 24
        static let addHeight: CGFloat = 36
        static let weekLabel: CGFloat = 78
        static let weekCardMin: CGFloat = 320
        static let weekCardMax: CGFloat = 400
        static let weekHeight: CGFloat = 52
        static let dragDistance: CGFloat = 6
        static let dragScale: CGFloat = 1.02
        static let dragSlot: Double = 0.35
        // Gallery
        static let galleryMin: CGFloat = 196
        static let galleryNumber: CGFloat = 26
        static let heatWeeks = 16
        static let heatCell: CGFloat = 10
        static let heatGap: CGFloat = 2
        static let heatRadius: CGFloat = 2
        // Editor
        static let weekdayChip: CGFloat = 34
        static let sheetWidth: CGFloat = 660
        static let sheetHeight: CGFloat = 700
        static let kindHeight: CGFloat = 68
        static let kindIcon: CGFloat = 20
        static let presetHeight: CGFloat = 54
        static let editorIcon: CGFloat = 56
        static let nameHeight: CGFloat = 48
        static let settingHeight: CGFloat = 44
        static let editorIconBox: CGFloat = 22
        static let pickerWidth: CGFloat = 460
        static let pickerHeight: CGFloat = 420
        static let pickerCell: CGFloat = 44
        static let pickerIcon: CGFloat = 38
        static let swatch: CGFloat = 26
        /** The pencil on the editor's icon. */
        static let badge: CGFloat = 20
        // Remind me
        static let ruleWidth: CGFloat = 640
        static let ruleHeight: CGFloat = 700
        static let ruleWord: CGFloat = 40
        static let wordHeight: CGFloat = 24
        static let spanWidth: CGFloat = 260
        static let dash: [CGFloat] = [4, 4]
        // Script
        static let scriptWidth: CGFloat = 580
        /// The command in the alert before a script's first run.
        static let confirmWidth: CGFloat = 400
        static let confirmHeight: CGFloat = 110
        static let commandHeight: CGFloat = 76
        static let modeHeight: CGFloat = 68
        static let afterWidth: CGFloat = 380
        static let chipIcon: CGFloat = 24
        static let chipHeight: CGFloat = 34
        static let tokenIcon: CGFloat = 20
        static let tinyField: CGFloat = 220
        /// Trophy tint: amber, readable on light and dark (yellow isn't on white).
        static let gold = Color(red: 0.85, green: 0.47, blue: 0.02)
    }

    /** Subscriptions (spec 2027-01-01, the canvas' sizes): rows, details, the add card and its dialogs. */
    enum Subs {
        static let edge: CGFloat = 28
        static let top: CGFloat = 24
        // Rows
        static let rowHeight: CGFloat = 48
        static let tile: CGFloat = 32
        static let mark: CGFloat = 22
        static let repeatGlyph: CGFloat = 0.64
        static let markGlyph: CGFloat = 0.48
        static let lineGap: CGFloat = 1
        static let sectionTop: CGFloat = 18
        static let captionBottom: CGFloat = 8
        static let captionIcon: CGFloat = 11
        /** A letter on its tile; currency signs of two characters are smaller. */
        static let letter: CGFloat = 0.5
        static let letters: CGFloat = 0.38
        static let buttonHeight: CGFloat = 28
        static let smallButton: CGFloat = 26
        static let mainButton: CGFloat = 32
        static let wideButton: CGFloat = 36
        // Details
        static let listMin: CGFloat = 480
        static let detailWidth: CGFloat = 360
        static let hero: CGFloat = 52
        static let heroGap: CGFloat = 14
        static let heroName: CGFloat = 20
        static let groupRadius: CGFloat = 10
        static let factHeight: CGFloat = 36
        static let factIcon: CGFloat = 14
        static let factGap: CGFloat = 10
        static let personHeight: CGFloat = 44
        static let personIcon: CGFloat = 26
        static let paymentHeight: CGFloat = 34
        static let paymentMark: CGFloat = 18
        static let chevron: CGFloat = 10
        static let payments = 3
        static let trialBar: CGFloat = 8
        static let stepsHeight: CGFloat = 26
        static let stepsRise: CGFloat = 16
        static let stepsLine: CGFloat = 2
        static let stepsShown = 3
        // First opening and the empty page
        static let pickWidth: CGFloat = 400
        static let pickTop: CGFloat = 96
        static let pickTitle: CGFloat = 22
        static let pickCheck: CGFloat = 20
        static let pickRows = 5
        static let fieldHeight: CGFloat = 36
        static let emptyWidth: CGFloat = 820
        static let firstLine: CGFloat = 44
        static let startHeight: CGFloat = 56
        static let startColumns = 4
        static let startGap: CGFloat = 10
        // The card and its dialogs
        static let cardWidth: CGFloat = 600
        static let cardPadding: CGFloat = 18
        static let cardTile: CGFloat = 40
        static let lineSize: CGFloat = 17
        static let fieldTile: CGFloat = 50
        static let fieldIcon: CGFloat = 15
        static let dialogWidth: CGFloat = 400
        static let dialogPadding: CGFloat = 20
        static let stepMark: CGFloat = 26
        static let amountField: CGFloat = 150
        static let peopleWidth: CGFloat = 260
        static let cardsWidth: CGFloat = 440
        static let cardsHeight: CGFloat = 380
        /** Longer lists change without moving rows. */
        /// How long the choice of a currency waits for the first sync, seconds.
        static let firstSync: Double = 8
        /// Seconds before a notification to ask what the other devices know.
        static let syncAhead: TimeInterval = 20
        static let animatedRows = 80
    }

    /** Countdown area (P6). */
    enum Countdown {
        static let cardMin: CGFloat = 230
        static let cardHeight: CGFloat = 190
        static let icon: CGFloat = 36
        static let number: CGFloat = 44
        static let sheetWidth: CGFloat = 460
    }

    /** Settings → Account & sync: the code for a phone, and the devices. */
    enum SignIn {
        /// The code, the number, the tick: all the same square, so nothing jumps.
        static let square: CGFloat = 196
        /// White around the code, at least; the modules are whole points (the owner's screen is 1x).
        static let quiet: CGFloat = 14
        static let half: CGFloat = 212
        static let number: CGFloat = 84
        static let mark: CGFloat = 48
        static let footer: CGFloat = 20
        static let codeTracking: CGFloat = 1
        /// The drawn code once it has ended.
        static let ended: Double = 0.12
        static let deviceIcon: CGFloat = 20
        /// Seconds the "Signed in" tick stays.
        static let tickStays: Double = 1.2
    }

    enum Size {
        static let heroIcon: CGFloat = 44
        static let summaryWidth: CGFloat = 420
        static let settingsWidth: CGFloat = 540
        static let settingsSidebar: CGFloat = 210
        static let settingsHeight: CGFloat = 560
        static let sidebarMin: CGFloat = 200
        static let sheetWidth: CGFloat = 380
        static let minRow: CGFloat = 40
        static let tagField: CGFloat = 90
        static let iconField: CGFloat = 44
        static let emojiCell: CGFloat = 32
        static let themeCard: CGFloat = 140
        static let themeSwatch: CGFloat = 44
        static let pickerWidth: CGFloat = 240
        static let pickerMaxHeight: CGFloat = 360
        static let filterWidth: CGFloat = 460
        static let filterFormHeight: CGFloat = 420
        static let swatch: CGFloat = 24
        static let listMin: CGFloat = 340
        static let detailMin: CGFloat = 320
    }
}
