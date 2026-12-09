package com.quartermaster.app;

import android.app.Activity;
import android.app.AlertDialog;
import android.content.res.ColorStateList;
import android.graphics.Color;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.graphics.drawable.RippleDrawable;
import android.os.Bundle;
import android.text.InputType;
import android.util.AtomicFile;
import android.view.View;
import android.widget.ArrayAdapter;
import android.widget.Button;
import android.widget.CheckBox;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.Spinner;
import android.widget.TextView;
import android.widget.Toast;

import com.quartermaster.app.GameState.Counter;
import com.quartermaster.app.GameState.Game;
import com.quartermaster.app.GameState.Pool;
import com.quartermaster.app.GameState.Session;
import com.quartermaster.app.GameState.SupplyVisibility;
import com.quartermaster.app.GameState.Visibility;

import java.io.File;
import java.io.FileNotFoundException;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.ObjectInputStream;
import java.io.ObjectOutputStream;
import java.text.DateFormat;
import java.text.NumberFormat;
import java.util.ArrayList;
import java.util.Date;
import java.util.List;

public final class MainActivity extends Activity {
    private static final int INK = Color.rgb(247, 239, 242);
    private static final int MUTED = Color.rgb(205, 189, 197);
    private static final int RED = Color.rgb(172, 45, 65);
    private static final int ACCENT = Color.rgb(255, 137, 149);
    private static final int BACKGROUND = Color.rgb(21, 18, 22);
    private static final int SURFACE = Color.rgb(37, 30, 39);
    private static final int SECONDARY = Color.rgb(53, 40, 52);
    private static final int CURRENT_TURN = Color.rgb(67, 33, 43);
    private LinearLayout body;
    private ScrollView screenScroll;
    private Runnable back;
    private GameState state;
    private AtomicFile storage;

    @Override
    public void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        storage = new AtomicFile(new File(getFilesDir(), "quartermaster.dat"));
        restore();
    }

    private void restore() {
        try (ObjectInputStream input = new ObjectInputStream(storage.openRead())) {
            state = (GameState) input.readObject();
        } catch (FileNotFoundException missing) {
            state = new GameState();
        } catch (IOException | ClassNotFoundException unreadable) {
            screen("QuarterMaster", null);
            label(body, "Your saved data could not be opened. Restart the app to retry.", 17);
            return;
        }
        home();
    }

    private void save() {
        FileOutputStream stream = null;
        try {
            stream = storage.startWrite();
            ObjectOutputStream output = new ObjectOutputStream(stream);
            output.writeObject(state);
            output.flush();
            storage.finishWrite(stream);
        } catch (IOException error) {
            if (stream != null) storage.failWrite(stream);
            restore();
            throw new IllegalArgumentException("Could not save your changes. Free up space and try again.", error);
        }
    }

    private void home() {
        screen("QuarterMaster", null);
        button(body, "Create a Game", this::starters, true);
        section("In progress");
        boolean running = false;
        for (Session session : state.sessions) {
            if (session.finished) continue;
            running = true;
            button(body, sessionTitle(session), () -> overview(session), false);
        }
        if (!running) label(body, "No sessions in progress.", 15);

        section("Saved Games");
        for (Game game : state.games) {
            LinearLayout card = card();
            label(card, game.name, 22);
            LinearLayout actions = row(card);
            button(actions, "Start", () -> setup(game, new ArrayList<>()), true);
            button(actions, "Edit", () -> gameEditor(new Game(game), game), false);
        }
        if (state.games.isEmpty()) {
            label(body, "Choose a starter or build a Game with your own counters.", 15);
        }

        section("History");
        boolean finished = false;
        for (int index = state.sessions.size() - 1; index >= 0; index--) {
            Session session = state.sessions.get(index);
            if (!session.finished) continue;
            finished = true;
            button(body, sessionTitle(session), () -> overview(session), false);
        }
        if (!finished) label(body, "Finished sessions will appear here.", 15);
    }

    private String sessionTitle(Session session) {
        String detail = session.finished || !session.game.turns
                ? String.join(", ", session.players)
                : "Turn: " + session.players.get(session.turn);
        return session.game.name + " · " + detail;
    }

    private void starters() {
        screen("Create a Game", this::home);
        for (Game starter : GameState.starters()) {
            button(body, starter.name, () -> gameEditor(starter, null), false);
        }
        button(body, "Create from scratch", () -> gameEditor(new Game(""), null), true);
    }

    private void gameEditor(Game game, Game original) {
        screen(original == null ? "Create a Game" : "Edit Game", original == null ? this::starters : this::home);
        EditText name = field(body, "Game name", game.name, false);
        CheckBox turns = check(body, "Track turns", game.turns);
        List<String> shortcuts = new ArrayList<>();
        shortcuts.add("None");
        for (Counter counter : game.counters) shortcuts.add(counter.name);
        Spinner shortcut = spinner(body, "Quick adjustments counter (with turn tracking)", shortcuts, game.shortcut + 1);
        Spinner finalRound = spinner(body, "Final round counter (with a score target and turn tracking)",
                shortcuts, game.finalRoundCounter == null ? 0 : game.finalRoundCounter + 1);
        Runnable update = () -> {
            game.name = value(name);
            game.turns = turns.isChecked();
            game.shortcut = shortcut.getSelectedItemPosition() - 1;
            int finalRoundSelection = finalRound.getSelectedItemPosition();
            game.finalRoundCounter = finalRoundSelection == 0 ? null : finalRoundSelection - 1;
        };
        section("Counters");
        for (int index = 0; index < game.counters.size(); index++) {
            int position = index;
            button(body, game.counters.get(index).name, () -> {
                update.run();
                counterEditor(game, original, position);
            }, false);
        }
        button(body, "Add counter", () -> {
            update.run();
            counterEditor(game, original, -1);
        }, false);
        section("Shared pools");
        for (int index = 0; index < game.pools.size(); index++) {
            int position = index;
            Pool pool = game.pools.get(index);
            button(body, pool.name + " · " + (pool.supply == null ? "Unlimited" : pool.supply + " total"), () -> {
                update.run();
                poolEditor(pool, updated -> {
                    game.pools.set(position, updated);
                    gameEditor(game, original);
                });
            }, false);
        }
        button(body, "Add shared pool", () -> {
            update.run();
            poolEditor(null, pool -> {
                game.pools.add(pool);
                gameEditor(game, original);
            });
        }, false);
        button(body, "Save Game", () -> attempt(() -> {
            update.run();
            if (game.name.isEmpty() || game.counters.isEmpty()) {
                throw new IllegalArgumentException("Enter a Game name and add at least one counter.");
            }
            if (game.finalRoundCounter != null
                    && (!game.turns || game.counters.get(game.finalRoundCounter).target == null)) {
                throw new IllegalArgumentException("Turn on turn tracking and set a score target for the final round counter.");
            }
            if (original == null) state.games.add(game);
            else state.games.set(state.games.indexOf(original), game);
            save();
            home();
        }), true);
    }

    private void counterEditor(Game game, Game original, int index) {
        Counter counter = index < 0 ? new Counter("", 0) : new Counter(game.counters.get(index));
        screen(index < 0 ? "Add counter" : "Edit counter", () -> gameEditor(game, original));
        EditText name = field(body, "Counter name", counter.name, false);
        EditText start = field(body, "Starting value", Integer.toString(counter.start), true);
        EditText min = field(body, "Minimum (optional)", text(counter.min), true);
        EditText max = field(body, "Maximum (optional)", text(counter.max), true);
        EditText quick = field(body, "Quick adjustments (comma separated)", presets(counter), false);
        EditText target = field(body, "Score target (optional)", text(counter.target), true);
        CheckBox shown = check(body, "Show on overview", counter.overview);
        CheckBox resource = check(body, "Include in total resource cards", counter.countsAsResourceCard);
        Spinner privacy = spinner(body, "Visibility in hosted play",
                java.util.Arrays.asList("Public", "Private to Players", "Private to All"),
                counter.visibility.ordinal());
        List<String> pools = new ArrayList<>();
        pools.add("None");
        for (Pool pool : game.pools) pools.add(pool.name);
        Spinner pool = spinner(body, "Shared pool", pools, counter.pool + 1);
        button(body, "Add shared pool", () -> poolEditor(null, added -> {
            game.pools.add(added);
            pools.add(added.name);
            ((ArrayAdapter<?>) pool.getAdapter()).notifyDataSetChanged();
            pool.setSelection(pools.size() - 1);
        }), false);
        button(body, "Save counter", () -> attempt(() -> {
            counter.name = value(name);
            if (counter.name.isEmpty()) throw new IllegalArgumentException("Enter a counter name.");
            counter.start = number(start);
            counter.min = optional(min);
            counter.max = optional(max);
            counter.target = optional(target);
            counter.overview = shown.isChecked();
            counter.countsAsResourceCard = resource.isChecked();
            counter.visibility = Visibility.values()[privacy.getSelectedItemPosition()];
            counter.pool = pool.getSelectedItemPosition() - 1;
            String presets = value(quick);
            String[] parts = presets.isEmpty() ? new String[0] : presets.split(",", -1);
            counter.quick = new int[parts.length];
            for (int position = 0; position < parts.length; position++) {
                int amount = Integer.parseInt(parts[position].trim());
                if (amount == 0 || amount == Integer.MIN_VALUE) throw new IllegalArgumentException("Enter nonzero quick adjustments.");
                counter.quick[position] = amount;
            }
            if (counter.pool >= 0 && game.pools.get(counter.pool).supply != null
                    && (counter.start < 0 || (counter.min != null && counter.min < 0))) {
                throw new IllegalArgumentException("A Limited pool cannot hold a negative starting value or minimum.");
            }
            counter.check(counter.start);
            if (index < 0) game.counters.add(counter);
            else game.counters.set(index, counter);
            gameEditor(game, original);
        }), true);
        if (index >= 0) {
            button(body, "Remove counter", () -> {
                game.counters.remove(index);
                if (game.shortcut == index) game.shortcut = -1;
                else if (game.shortcut > index) game.shortcut--;
                if (game.finalRoundCounter != null) {
                    if (game.finalRoundCounter == index) game.finalRoundCounter = null;
                    else if (game.finalRoundCounter > index) game.finalRoundCounter--;
                }
                gameEditor(game, original);
            }, false);
        }
    }

    private void poolEditor(Pool existing, java.util.function.Consumer<Pool> onSave) {
        LinearLayout form = form();
        EditText name = field(form, "Pool name", existing == null ? "" : existing.name, false);
        EditText supply = field(form, "Total supply (blank for Unlimited)", existing == null ? "" : text(existing.supply), true);
        Spinner visible = spinner(form, "Show remaining supply to",
                java.util.Arrays.asList("Everyone", "Host only", "No one during play"),
                existing == null ? 0 : existing.visibility.ordinal());
        dialog("Shared pool", form, "Save pool", () -> {
            Integer total = optional(supply);
            if (value(name).isEmpty() || (total != null && total < 0)) {
                throw new IllegalArgumentException("Enter a pool name and a nonnegative supply or leave supply blank.");
            }
            onSave.accept(new Pool(value(name), total, SupplyVisibility.values()[visible.getSelectedItemPosition()]));
        });
    }

    private void setup(Game game, List<String> roster) {
        screen("Start " + game.name, this::home);
        label(body, "Shared phone", 18);
        EditText names = field(body, "Player names in turn order (one per line)", String.join("\n", roster), false);
        names.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_FLAG_MULTI_LINE | InputType.TYPE_TEXT_FLAG_CAP_WORDS);
        names.setMinLines(3);
        EditText first = game.turns ? field(body, "Starting player number", "1", true) : null;
        button(body, "Start session", () -> attempt(() -> {
            List<String> players = new ArrayList<>();
            for (String line : value(names).split("\n")) {
                String name = line.trim();
                if (name.isEmpty()) continue;
                for (String player : players) {
                    if (name.equalsIgnoreCase(player)) throw new IllegalArgumentException("Give each seat a distinct player name.");
                }
                players.add(name);
            }
            int turn = first == null ? 0 : number(first) - 1;
            if (turn < 0 || turn >= players.size()) throw new IllegalArgumentException("Enter players and a valid starting seat.");
            Session session = new Session(game, players, turn);
            state.sessions.add(session);
            save();
            overview(session);
        }), true);
    }

    private void overview(Session session) {
        screen(session.game.name, this::home);
        GameState.FinalRound finalRound = session.finalRound;
        boolean finalRoundComplete = finalRound != null && finalRound.turnsLeft == 0;
        Runnable refresh = () -> {
            int offset = screenScroll.getScrollY();
            overview(session);
            ScrollView updated = screenScroll;
            updated.post(() -> updated.scrollTo(0, offset));
        };
        if (session.finished) {
            label(body, session.winners.isEmpty() ? "Finished" : "Winners · " + String.join(", ", session.winners), 20);
        }
        section("Players");
        for (int player = 0; player < session.players.size(); player++) {
            int seat = player;
            LinearLayout card = card();
            boolean current = !session.finished && !finalRoundComplete && session.game.turns && player == session.turn;
            GradientDrawable surface = background(current ? CURRENT_TURN : SURFACE);
            if (current) surface.setStroke(dp(1), ACCENT);
            card.setBackground(tappable(surface));
            card.setOnClickListener(view -> player(session, seat));
            card.setFocusable(true);
            TextView name = label(card, session.players.get(player), 20);
            name.setTypeface(Typeface.DEFAULT, Typeface.BOLD);
            if (current) {
                name.setTextColor(ACCENT);
                label(card, "Current turn", 14).setTextColor(ACCENT);
            }
            long resourceCards = 0;
            boolean showResourceCards = false;
            for (int index = 0; index < session.game.counters.size(); index++) {
                Counter counter = session.game.counters.get(index);
                int amount = session.values[player][index];
                if (counter.overview) label(card, counter.name + "  " + amount, 16).setTextColor(MUTED);
                if (counter.countsAsResourceCard) {
                    showResourceCards = true;
                    resourceCards += amount;
                }
                if (counter.target != null && amount >= counter.target) {
                    label(card, counter.name + " target reached", 15);
                }
            }
            if (showResourceCards) label(card, "Total resource cards  " + resourceCards, 16).setTextColor(MUTED);
        }
        if (!session.finished && finalRound != null) {
            section(finalRoundComplete ? "Final round complete" : "Final round");
            String leader = session.players.get(finalRound.leader);
            NumberFormat numbers = NumberFormat.getIntegerInstance();
            String leadingScore = numbers.format(finalRound.score);
            String status = finalRoundComplete
                    ? leader + " leads with " + leadingScore
                    : leadingScore + " to beat · " + leader + " leads · " + finalRound.turnsLeft
                            + (finalRound.turnsLeft == 1 ? " turn left" : " turns left");
            label(body, status, 17).setTextColor(ACCENT);
            if (!finalRoundComplete) {
                long gap = session.finalRoundScoreGap();
                String progress;
                if (gap > 0) {
                    progress = numbers.format(gap) + " behind · " + numbers.format(gap + 1) + " more to take the lead";
                } else if (gap == 0) {
                    progress = "Tied · 1 more to take the lead";
                } else {
                    progress = numbers.format(-gap) + " ahead · End the turn to take the lead";
                }
                label(body, session.players.get(session.turn) + " · " + progress, 16);
            }
        }
        if (!session.finished && !finalRoundComplete && session.game.turns && session.game.shortcut >= 0) {
            section("Quick adjustments");
            LinearLayout controls = card();
            Counter counter = session.game.counters.get(session.game.shortcut);
            label(controls, counter.name + " · " + session.players.get(session.turn), 18);
            adjustmentControls(controls, session, session.turn, session.game.shortcut, refresh);
        }
        boolean supplies = false;
        for (int index = 0; index < session.game.pools.size(); index++) {
            Pool pool = session.game.pools.get(index);
            if (!session.finished && pool.visibility == SupplyVisibility.HIDDEN_DURING_PLAY) continue;
            if (!supplies) section("Shared pools");
            supplies = true;
            label(body, pool.name + " · " + (pool.supply == null ? "Unlimited" : session.remaining[index] + " left"), 17);
        }
        section("Session");
        button(body, "Activity", () -> activity(session), false);
        if (session.finished) {
            button(body, "Rematch", () -> setup(session.game, session.players), true);
            button(body, "Reopen session", () -> change(session::reopen, () -> overview(session)), false);
        } else {
            if (session.game.turns && !finalRoundComplete) {
                button(body, "Next turn", () -> change(session::nextTurn, refresh), true);
            }
            if (session.players.size() > 1) button(body, "Transfer or trade", () -> transfer(session), false);
            if (session.canUndo()) button(body, "Undo last transaction", () -> change(session::undo, refresh), false);
            button(body, "Finish session", () -> finish(session), false);
        }
    }

    private void player(Session session, int seat) {
        screen(session.players.get(seat), () -> overview(session));
        for (int index = 0; index < session.game.counters.size(); index++) {
            Counter counter = session.game.counters.get(index);
            LinearLayout card = card();
            label(card, counter.name, 17);
            label(card, Integer.toString(session.values[seat][index]), 32);
            if (!session.finished) adjustmentControls(card, session, seat, index, () -> player(session, seat));
        }
    }

    private void adjustmentControls(LinearLayout container, Session session, int seat, int counter, Runnable refresh) {
        int[] amounts = session.game.counters.get(counter).quick;
        for (int start = 0; start < amounts.length; start += 4) {
            LinearLayout presets = row(container);
            for (int index = start; index < Math.min(start + 4, amounts.length); index++) {
                int amount = amounts[index];
                button(presets, (amount > 0 ? "+" : "") + amount,
                        () -> change(() -> session.adjust(seat, counter, amount), refresh), false);
            }
        }
        button(container, "Custom amount", () -> custom(session, seat, counter, refresh), true);
    }

    private void custom(Session session, int player, int counter, Runnable refresh) {
        LinearLayout form = form();
        EditText amount = field(form, "Amount (+ add, − subtract)", "", true);
        dialog(session.players.get(player) + " · " + session.game.counters.get(counter).name,
                form, "Apply", () -> {
                    session.adjust(player, counter, number(amount));
                    save();
                    refresh.run();
                });
    }

    private void transfer(Session session) {
        LinearLayout form = form();
        Spinner from = spinner(form, "First player", session.players, 0);
        Spinner to = spinner(form, "Second player", session.players, 1);
        label(form, "Positive amounts go to the second player. Negative amounts go to the first.", 15);
        List<EditText> fields = new ArrayList<>();
        for (Counter counter : session.game.counters) fields.add(field(form, counter.name, "", true));
        EditText note = field(form, "Note (optional)", "", false);
        dialog("Transfer or trade", form, "Confirm", () -> {
            int[] amounts = new int[fields.size()];
            for (int index = 0; index < amounts.length; index++) {
                Integer amount = optional(fields.get(index));
                amounts[index] = amount == null ? 0 : Math.negateExact(amount);
            }
            session.transfer(from.getSelectedItemPosition(), to.getSelectedItemPosition(), amounts, value(note));
            save();
            overview(session);
        });
    }

    private void activity(Session session) {
        screen("Activity", () -> overview(session));
        DateFormat format = DateFormat.getDateTimeInstance(DateFormat.MEDIUM, DateFormat.SHORT);
        for (int index = session.activity.size() - 1; index >= 0; index--) {
            GameState.Entry entry = session.activity.get(index);
            LinearLayout card = card();
            label(card, entry.description, 17);
            label(card, format.format(new Date(entry.time)), 14);
        }
    }

    private void finish(Session session) {
        LinearLayout form = form();
        label(form, "Select one or more winners, or leave the result blank.", 16);
        List<CheckBox> choices = new ArrayList<>();
        for (int seat = 0; seat < session.players.size(); seat++) {
            GameState.FinalRound round = session.finalRound;
            boolean suggested = round != null && round.turnsLeft == 0 && round.leader == seat;
            choices.add(check(form, session.players.get(seat), suggested));
        }
        dialog("Finish session", form, "Finish", () -> {
            List<String> winners = new ArrayList<>();
            for (CheckBox choice : choices) if (choice.isChecked()) winners.add(choice.getText().toString());
            session.finish(winners);
            save();
            overview(session);
        });
    }

    private void change(Runnable action, Runnable refresh) {
        attempt(() -> {
            action.run();
            save();
            refresh.run();
        });
    }

    private boolean attempt(Runnable action) {
        try {
            action.run();
            return true;
        } catch (NumberFormatException error) {
            toast("Enter a whole number in each amount field.");
        } catch (ArithmeticException error) {
            toast("That amount is too large.");
        } catch (IllegalArgumentException error) {
            toast(error.getMessage());
        }
        return false;
    }

    private void screen(String title, Runnable parent) {
        back = parent;
        ScrollView scroll = new ScrollView(this);
        screenScroll = scroll;
        scroll.setFillViewport(true);
        scroll.setBackgroundColor(BACKGROUND);
        body = form();
        scroll.addView(body);
        setContentView(scroll);
        if (parent != null) button(body, "Back", parent, false);
        TextView heading = label(body, title, 34);
        heading.setTypeface(Typeface.DEFAULT, Typeface.BOLD);
    }

    @Override
    public void onBackPressed() {
        if (back == null) super.onBackPressed();
        else back.run();
    }

    private void section(String title) {
        TextView heading = label(body, title, 21);
        heading.setTypeface(Typeface.DEFAULT, Typeface.BOLD);
        heading.setPadding(0, dp(18), 0, dp(5));
    }

    private LinearLayout form() {
        LinearLayout layout = new LinearLayout(this);
        layout.setOrientation(LinearLayout.VERTICAL);
        layout.setPadding(dp(20), dp(14), dp(20), dp(24));
        return layout;
    }

    private LinearLayout card() {
        LinearLayout card = form();
        card.setPadding(dp(16), dp(12), dp(16), dp(12));
        card.setBackground(background(SURFACE));
        LinearLayout.LayoutParams params = new LinearLayout.LayoutParams(-1, -2);
        params.bottomMargin = dp(8);
        body.addView(card, params);
        return card;
    }

    private LinearLayout row(LinearLayout parent) {
        LinearLayout row = new LinearLayout(this);
        parent.addView(row, new LinearLayout.LayoutParams(-1, -2));
        return row;
    }

    private TextView label(LinearLayout parent, String text, int size) {
        TextView view = new TextView(this);
        view.setText(text);
        view.setTextSize(size);
        view.setTextColor(INK);
        parent.addView(view, new LinearLayout.LayoutParams(-1, -2));
        return view;
    }

    private void button(LinearLayout parent, String text, Runnable action, boolean primary) {
        Button button = new Button(this);
        button.setText(text);
        button.setAllCaps(false);
        button.setMinHeight(dp(48));
        button.setMinimumHeight(dp(48));
        button.setTextColor(primary ? Color.WHITE : ACCENT);
        button.setBackground(tappable(background(primary ? RED : SECONDARY)));
        button.setOnClickListener(view -> action.run());
        LinearLayout.LayoutParams params = parent.getOrientation() == LinearLayout.HORIZONTAL
                ? new LinearLayout.LayoutParams(0, -2, 1)
                : new LinearLayout.LayoutParams(-1, -2);
        params.topMargin = dp(6);
        if (parent.getOrientation() == LinearLayout.HORIZONTAL && parent.getChildCount() > 0) {
            params.leftMargin = dp(6);
        }
        parent.addView(button, params);
    }

    private GradientDrawable background(int color) {
        GradientDrawable background = new GradientDrawable();
        background.setColor(color);
        background.setCornerRadius(dp(12));
        return background;
    }

    private RippleDrawable tappable(GradientDrawable surface) {
        return new RippleDrawable(ColorStateList.valueOf(0x30FFFFFF), surface, null);
    }

    private EditText field(LinearLayout parent, String title, String initial, boolean numeric) {
        TextView caption = label(parent, title, 14);
        caption.setPadding(0, dp(10), 0, 0);
        EditText view = new EditText(this);
        view.setId(View.generateViewId());
        caption.setLabelFor(view.getId());
        view.setInputType(numeric ? InputType.TYPE_CLASS_NUMBER | InputType.TYPE_NUMBER_FLAG_SIGNED
                : InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_FLAG_CAP_SENTENCES);
        view.setText(initial);
        parent.addView(view, new LinearLayout.LayoutParams(-1, -2));
        return view;
    }

    private CheckBox check(LinearLayout parent, String title, boolean checked) {
        CheckBox check = new CheckBox(this);
        check.setText(title);
        check.setChecked(checked);
        parent.addView(check);
        return check;
    }

    private Spinner spinner(LinearLayout parent, String title, List<String> choices, int selected) {
        TextView caption = label(parent, title, 14);
        caption.setPadding(0, dp(10), 0, 0);
        Spinner spinner = new Spinner(this);
        spinner.setId(View.generateViewId());
        caption.setLabelFor(spinner.getId());
        spinner.setMinimumHeight(dp(48));
        ArrayAdapter<String> adapter = new ArrayAdapter<>(this, android.R.layout.simple_spinner_item, choices);
        adapter.setDropDownViewResource(android.R.layout.simple_spinner_dropdown_item);
        spinner.setAdapter(adapter);
        spinner.setSelection(selected);
        parent.addView(spinner, new LinearLayout.LayoutParams(-1, -2));
        return spinner;
    }

    private void dialog(String title, LinearLayout form, String confirm, Runnable action) {
        ScrollView scroll = new ScrollView(this);
        scroll.addView(form);
        AlertDialog dialog = new AlertDialog.Builder(this)
                .setTitle(title)
                .setView(scroll)
                .setNegativeButton("Cancel", null)
                .setPositiveButton(confirm, null)
                .create();
        dialog.show();
        dialog.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener(view -> {
            if (attempt(action)) dialog.dismiss();
        });
    }

    private int dp(int size) {
        return Math.round(size * getResources().getDisplayMetrics().density);
    }

    private void toast(String message) {
        Toast.makeText(this, message, Toast.LENGTH_LONG).show();
    }

    private static String value(EditText input) {
        return input.getText().toString().trim();
    }

    private static int number(EditText input) {
        return Integer.parseInt(value(input));
    }

    private static Integer optional(EditText input) {
        return value(input).isEmpty() ? null : number(input);
    }

    private static String text(Integer value) {
        return value == null ? "" : value.toString();
    }

    private static String presets(Counter counter) {
        List<String> values = new ArrayList<>();
        for (int amount : counter.quick) values.add(Integer.toString(amount));
        return String.join(", ", values);
    }
}
