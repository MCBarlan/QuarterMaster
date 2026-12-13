package com.quartermaster.app;

import java.io.Serializable;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

final class GameState implements Serializable {
    private static final long serialVersionUID = 1L;
    final List<Game> games = new ArrayList<>();
    final List<Session> sessions = new ArrayList<>();

    enum Visibility { PUBLIC, PRIVATE_TO_PLAYERS, PRIVATE_TO_ALL }
    enum SupplyVisibility { EVERYONE, HOST_ONLY, HIDDEN_DURING_PLAY }

    static final class Counter implements Serializable {
        private static final long serialVersionUID = 1L;
        String name;
        int start;
        Integer min;
        Integer max;
        int[] quick = {-5, -1, 1, 5};
        boolean overview = true;
        boolean countsAsResourceCard;
        Visibility visibility = Visibility.PUBLIC;
        Integer target;
        int pool = -1;

        Counter(String name, int start) {
            this.name = name;
            this.start = start;
        }

        Counter(Counter source) {
            this(source.name, source.start);
            min = source.min;
            max = source.max;
            quick = source.quick.clone();
            overview = source.overview;
            countsAsResourceCard = source.countsAsResourceCard;
            visibility = source.visibility;
            target = source.target;
            pool = source.pool;
        }

        void check(int value) {
            if ((min != null && value < min) || (max != null && value > max)) {
                throw new IllegalArgumentException(name + " is outside its configured limits.");
            }
        }
    }

    static final class Pool implements Serializable {
        private static final long serialVersionUID = 1L;
        final String name;
        final Integer supply;
        final SupplyVisibility visibility;

        Pool(String name, Integer supply, SupplyVisibility visibility) {
            this.name = name;
            this.supply = supply;
            this.visibility = visibility;
        }
    }

    static final class Game implements Serializable {
        private static final long serialVersionUID = 1L;
        String name;
        boolean turns;
        int shortcut = -1;
        Integer finalRoundCounter;
        final List<Counter> counters = new ArrayList<>();
        final List<Pool> pools = new ArrayList<>();

        Game(String name) {
            this.name = name;
        }

        Game(Game source) {
            this(source.name);
            turns = source.turns;
            shortcut = source.shortcut;
            finalRoundCounter = source.finalRoundCounter;
            pools.addAll(source.pools);
            for (Counter counter : source.counters) counters.add(new Counter(counter));
        }
    }

    static final class Entry implements Serializable {
        private static final long serialVersionUID = 1L;
        final long time = System.currentTimeMillis();
        final String description;
        final int player;
        final int recipient;
        final int[] amounts;
        boolean reversed;
        Integer endedTurn;
        Integer reverses;

        Entry(String description, int player, int recipient, int[] amounts) {
            this.description = description;
            this.player = player;
            this.recipient = recipient;
            this.amounts = amounts;
        }
    }

    static final class Session implements Serializable {
        private static final long serialVersionUID = 1L;
        final Game game;
        final List<String> players;
        final int[][] values;
        final int[] remaining;
        final List<Entry> activity = new ArrayList<>();
        final List<String> winners = new ArrayList<>();
        boolean finished;
        int turn;
        FinalRound finalRound;
        HostedGame hosted;

        Session(Game game, List<String> players, int turn) {
            if (players.isEmpty() || game.counters.isEmpty()) {
                throw new IllegalArgumentException("Add at least one player and one counter.");
            }
            this.game = new Game(game);
            this.players = new ArrayList<>(players);
            this.turn = turn;
            values = new int[players.size()][game.counters.size()];
            remaining = new int[game.pools.size()];
            for (int pool = 0; pool < remaining.length; pool++) {
                Integer supply = game.pools.get(pool).supply;
                remaining[pool] = supply == null ? -1 : supply;
            }
            for (int[] player : values) {
                for (int index = 0; index < player.length; index++) {
                    Counter counter = game.counters.get(index);
                    checkValue(counter, counter.start);
                    player[index] = counter.start;
                    if (isLimited(counter)) remaining[counter.pool] = poolAfter(counter.pool, -(long) counter.start);
                }
            }
            record("Session started");
        }

        void adjust(int player, int index, int amount) {
            if (amount == 0) return;
            int[] amounts = new int[game.counters.size()];
            amounts[index] = amount;
            apply(player, -1, amounts);
            activity.add(new Entry(players.get(player) + " · " + describe(amounts), player, -1, amounts));
        }

        void transfer(int sender, int recipient, int[] amounts, String note) {
            if (sender == recipient) throw new IllegalArgumentException("Choose two different players.");
            boolean hasAmount = false;
            for (int amount : amounts) hasAmount |= amount != 0;
            if (!hasAmount) throw new IllegalArgumentException("Enter at least one amount.");
            apply(sender, recipient, amounts);
            String description = players.get(sender) + " → " + players.get(recipient) + " · " + describe(negate(amounts));
            if (!note.trim().isEmpty()) description += "\n" + note;
            activity.add(new Entry(description, sender, recipient, amounts.clone()));
        }

        private String describe(int[] amounts) {
            List<String> parts = new ArrayList<>();
            for (int index = 0; index < amounts.length; index++) {
                int amount = amounts[index];
                if (amount != 0) parts.add((amount > 0 ? "+" : "") + amount + " " + game.counters.get(index).name);
            }
            return String.join(", ", parts);
        }

        private void apply(int player, int recipient, int[] amounts) {
            requireOpen();
            int[] nextValues = values[player].clone();
            int[] nextRecipient = recipient < 0 ? null : values[recipient].clone();
            long[] supplyDeltas = new long[remaining.length];
            for (int index = 0; index < amounts.length; index++) {
                if (amounts[index] == 0) continue;
                Math.negateExact(amounts[index]);
                Counter counter = game.counters.get(index);
                nextValues[index] = Math.addExact(nextValues[index], amounts[index]);
                checkValue(counter, nextValues[index]);
                if (nextRecipient != null) {
                    nextRecipient[index] = Math.subtractExact(nextRecipient[index], amounts[index]);
                    checkValue(counter, nextRecipient[index]);
                } else if (isLimited(counter)) {
                    supplyDeltas[counter.pool] -= amounts[index];
                }
            }
            int[] nextSupply = remaining.clone();
            for (int pool = 0; pool < supplyDeltas.length; pool++) {
                if (supplyDeltas[pool] != 0) nextSupply[pool] = poolAfter(pool, supplyDeltas[pool]);
            }
            values[player] = nextValues;
            if (recipient >= 0) values[recipient] = nextRecipient;
            System.arraycopy(nextSupply, 0, remaining, 0, remaining.length);
        }

        private boolean isLimited(Counter counter) {
            return counter.pool >= 0 && game.pools.get(counter.pool).supply != null;
        }

        private void checkValue(Counter counter, int value) {
            counter.check(value);
            if (isLimited(counter) && value < 0) {
                throw new IllegalArgumentException(counter.name + " cannot go below zero while linked to a Limited pool.");
            }
        }

        private int poolAfter(int pool, long delta) {
            long value = remaining[pool] + delta;
            if (value < 0) throw new IllegalArgumentException(game.pools.get(pool).name + " cannot cover that amount.");
            return Math.toIntExact(value);
        }

        boolean canUndo() {
            return !finished && lastAdjustment() != null;
        }

        void undo() {
            Entry entry = lastAdjustment();
            if (entry == null) return;
            apply(entry.player, entry.recipient, negate(entry.amounts));
            entry.reversed = true;
            record("Undid: " + entry.description);
            activity.get(activity.size() - 1).reverses = activity.indexOf(entry);
            rebuildFinalRound();
        }

        private Entry lastAdjustment() {
            for (int index = activity.size() - 1; index >= 0; index--) {
                Entry entry = activity.get(index);
                if (entry.amounts != null && !entry.reversed) return entry;
            }
            return null;
        }

        private static int[] negate(int[] amounts) {
            int[] result = new int[amounts.length];
            for (int index = 0; index < amounts.length; index++) result[index] = Math.negateExact(amounts[index]);
            return result;
        }

        void nextTurn() {
            requireOpen();
            if (finalRound != null && finalRound.turnsLeft == 0) return;
            Entry entry = new Entry("Turn passed to " + players.get((turn + 1) % players.size()), -1, -1, null);
            entry.endedTurn = turn;
            activity.add(entry);
            if (game.finalRoundCounter != null) {
                int counter = game.finalRoundCounter;
                scoreAtTurnEnd(turn, values[turn][counter], game.counters.get(counter).target);
            }
            turn = (turn + 1) % players.size();
        }

        long finalRoundScoreGap() {
            return (long) finalRound.score - values[turn][game.finalRoundCounter];
        }

        private void scoreAtTurnEnd(int seat, int score, int target) {
            if (finalRound == null) {
                if (score >= target) finalRound = new FinalRound(seat, score, players.size() - 1);
            } else if (finalRound.turnsLeft > 0 && seat != finalRound.leader) {
                if (score > finalRound.score) {
                    finalRound = new FinalRound(seat, score, players.size() - 1);
                } else {
                    finalRound.turnsLeft--;
                }
            }
        }

        private void rebuildFinalRound() {
            if (game.finalRoundCounter == null) return;
            int counter = game.finalRoundCounter;
            int[] scores = new int[players.size()];
            Arrays.fill(scores, game.counters.get(counter).start);
            finalRound = null;
            for (Entry entry : activity) {
                if (entry.amounts != null && !entry.reversed) {
                    scores[entry.player] += entry.amounts[counter];
                    if (entry.recipient >= 0) scores[entry.recipient] -= entry.amounts[counter];
                }
                if (entry.endedTurn != null) {
                    scoreAtTurnEnd(entry.endedTurn, scores[entry.endedTurn], game.counters.get(counter).target);
                }
            }
        }

        void finish(List<String> result) {
            requireOpen();
            if (hosted != null) {
                for (HostedGame.Offer offer : hosted.offers) offer.closed = true;
            }
            winners.addAll(result);
            finished = true;
            record(result.isEmpty() ? "Session finished" : "Winners: " + String.join(", ", result));
        }

        void reopen() {
            finished = false;
            winners.clear();
            record("Session reopened");
        }

        private void requireOpen() {
            if (finished) throw new IllegalArgumentException("Reopen the session to make changes.");
        }

        private void record(String description) {
            activity.add(new Entry(description, -1, -1, null));
        }
    }

    static final class FinalRound implements Serializable {
        private static final long serialVersionUID = 1L;
        final int leader;
        final int score;
        int turnsLeft;

        FinalRound(int leader, int score, int turnsLeft) {
            this.leader = leader;
            this.score = score;
            this.turnsLeft = turnsLeft;
        }
    }

    static List<Game> starters() {
        Game farkle = new Game("Farkle");
        farkle.turns = true;
        farkle.shortcut = 0;
        farkle.finalRoundCounter = 0;
        Counter score = new Counter("Score", 0);
        score.min = 0;
        score.target = 10_000;
        score.quick = new int[]{50, 100, 500, 1000};
        farkle.counters.add(score);

        Game monopoly = new Game("Monopoly");
        monopoly.turns = true;
        monopoly.pools.add(new Pool("Bank", null, SupplyVisibility.EVERYONE));
        Counter money = new Counter("Money", 1500);
        money.min = 0;
        money.pool = 0;
        money.quick = new int[]{-50, -10, 10, 200};
        monopoly.counters.add(money);

        Game risk = new Game("Risk");
        risk.turns = true;
        for (String name : Arrays.asList("Reinforcements", "Territories", "Cards")) {
            Counter counter = new Counter(name, 0);
            counter.min = 0;
            risk.counters.add(counter);
        }

        Game catan = new Game("Catan");
        catan.turns = true;
        Counter points = new Counter("Victory points", 0);
        points.min = 0;
        catan.counters.add(points);
        for (String resource : Arrays.asList("Wood", "Brick", "Sheep", "Wheat", "Ore")) {
            Counter counter = new Counter(resource, 0);
            counter.min = 0;
            counter.quick = new int[]{-2, -1, 1, 2};
            counter.overview = false;
            counter.countsAsResourceCard = true;
            counter.visibility = Visibility.PRIVATE_TO_ALL;
            counter.pool = catan.pools.size();
            catan.pools.add(new Pool(resource + " supply", 19, SupplyVisibility.HIDDEN_DURING_PLAY));
            catan.counters.add(counter);
        }
        return Arrays.asList(farkle, monopoly, risk, catan);
    }
}
