package com.quartermaster.app;

import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

import java.io.Serializable;
import java.security.SecureRandom;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

final class HostedGame implements Serializable {
    static final String BAD_CODE = "Check the host's access code.";
    private static final long serialVersionUID = 1L;
    final String code = String.format(Locale.ROOT, "%06d", new SecureRandom().nextInt(1_000_000));
    final String[] devices;
    final Map<String, String> requests = new LinkedHashMap<>();
    final List<Offer> offers = new ArrayList<>();

    static final class Offer implements Serializable {
        private static final long serialVersionUID = 1L;
        final int sender;
        final int recipient;
        final int[] amounts;
        final String note;
        boolean closed;

        Offer(int sender, int recipient, int[] amounts, String note) {
            this.sender = sender;
            this.recipient = recipient;
            this.amounts = amounts.clone();
            this.note = note;
        }

        String summary(GameState.Session session) {
            List<String> parts = new ArrayList<>();
            for (int index = 0; index < amounts.length; index++) {
                int amount = amounts[index];
                if (amount == 0) continue;
                String giver = session.players.get(amount < 0 ? sender : recipient);
                parts.add(giver + " pays " + Math.abs((long) amount) + " " + session.game.counters.get(index).name);
            }
            String direction = session.players.get(sender) + " → " + session.players.get(recipient);
            return direction + "\n" + String.join("\n", parts) + (note.isEmpty() ? "" : "\n" + note);
        }
    }

    HostedGame(int seats) {
        devices = new String[seats];
    }

    boolean remote(int seat) {
        return seat >= 0 && devices[seat] != null;
    }

    void assign(String token, int seat) {
        if (!requests.containsKey(token) || remote(seat)) throw new IllegalArgumentException("That seat is unavailable.");
        devices[seat] = token;
        requests.remove(token);
    }

    void propose(GameState.Session session, int sender, int recipient, int[] amounts, String note) {
        if (session.finished || sender == recipient || recipient < 0 || recipient >= devices.length
                || amounts.length != session.game.counters.size() || note.length() > 300
                || Arrays.stream(amounts).allMatch(amount -> amount == 0)
                || Arrays.stream(amounts).anyMatch(amount -> amount == Integer.MIN_VALUE)) {
            throw new IllegalArgumentException("Choose two different players, enter valid amounts, and keep the note under 301 characters.");
        }
        if (offers.stream().filter(offer -> !offer.closed).count() >= 24) {
            throw new IllegalArgumentException("Resolve a pending offer before adding another.");
        }
        offers.add(new Offer(sender, recipient, amounts, note));
    }

    void resolve(GameState.Session session, int actor, int id, String action) {
        if (session.finished || id < 0 || id >= offers.size()) throw new IllegalArgumentException("Offer is unavailable.");
        Offer offer = offers.get(id);
        if (offer.closed || actor != ("withdraw".equals(action) ? offer.sender : offer.recipient)) {
            throw new IllegalArgumentException("You cannot act on this offer.");
        }
        if ("accept".equals(action)) session.transfer(offer.sender, offer.recipient, offer.amounts, offer.note);
        offer.closed = true;
    }

    JSONObject respond(GameState.Session session, JSONObject request, Runnable save) throws JSONException {
        if (!code.equals(request.optString("code"))) return status(BAD_CODE);
        String token = request.optString("token");
        if (!token.matches("[0-9a-f-]{36}")) return status("Invalid device identifier.");
        String action = request.optString("action");
        int seat = -1;
        for (int index = 0; index < devices.length; index++) {
            if (token.equals(devices[index])) seat = index;
        }
        if (seat < 0) {
            if (!"sync".equals(action) || session.finished) return status("This phone has no seat in the game.");
            String name = request.optString("name").trim();
            if (name.isEmpty() || name.length() > 40) return status("Enter a name of 1 to 40 characters.");
            if (!requests.containsKey(token)) {
                if (requests.size() >= 24) return status("The host has too many pending requests.");
                requests.put(token, name);
                save.run();
            }
            return status("Waiting for the host to approve your seat.");
        }
        switch (action) {
            case "sync":
                break;
            case "adjust":
                int counter = request.getInt("counter");
                if (counter < 0 || counter >= session.game.counters.size()) return status("Unknown counter.");
                session.adjust(seat, counter, request.getInt("amount"));
                save.run();
                break;
            case "end":
                if (!session.game.turns || session.turn != seat) return status("It is not your turn.");
                session.nextTurn();
                save.run();
                break;
            case "propose":
                JSONArray offered = request.getJSONArray("amounts");
                if (offered.length() != session.game.counters.size()) return status("Unknown counters.");
                int[] amounts = new int[offered.length()];
                for (int index = 0; index < amounts.length; index++) amounts[index] = offered.getInt(index);
                propose(session, seat, request.getInt("recipient"), amounts, request.optString("note"));
                save.run();
                break;
            case "accept":
            case "decline":
            case "withdraw":
                resolve(session, seat, request.getInt("offer"), action);
                save.run();
                break;
            default:
                return status("Unknown action.");
        }
        JSONObject response = new JSONObject();
        response.put("seat", seat);
        response.put("game", session.game.name);
        response.put("finished", session.finished);
        response.put("winners", new JSONArray(session.winners));
        boolean roundDone = session.finalRound != null && session.finalRound.turnsLeft == 0;
        response.put("turn", session.game.turns && !roundDone && !session.finished ? session.turn : -1);
        if (session.finalRound != null
                && session.game.counters.get(session.game.finalRoundCounter).visibility == GameState.Visibility.PUBLIC) {
            GameState.FinalRound round = session.finalRound;
            response.put("finalRound", new JSONObject().put("score", round.score).put("left", round.turnsLeft)
                    .put("leader", session.players.get(round.leader)));
        }
        JSONArray players = new JSONArray();
        for (int player = 0; player < session.players.size(); player++) {
            JSONObject row = new JSONObject();
            row.put("name", session.players.get(player));
            JSONArray values = new JSONArray();
            long cards = 0;
            boolean countCards = false;
            for (int index = 0; index < session.game.counters.size(); index++) {
                GameState.Counter counter = session.game.counters.get(index);
                int score = session.values[player][index];
                if (counter.countsAsResourceCard) {
                    cards += score;
                    countCards = true;
                }
                if (player != seat && (!counter.overview || counter.visibility != GameState.Visibility.PUBLIC)) continue;
                JSONObject value = new JSONObject();
                value.put("name", counter.name).put("amount", score).put("index", index).put("overview", counter.overview);
                if (player == seat) {
                    JSONArray presets = new JSONArray();
                    for (int preset : counter.quick) presets.put(preset);
                    value.put("presets", presets);
                }
                values.put(value);
            }
            if (countCards) row.put("cards", cards);
            players.put(row.put("values", values));
        }
        response.put("players", players);
        JSONArray pending = new JSONArray();
        for (int id = 0; id < offers.size(); id++) {
            Offer offer = offers.get(id);
            if (!offer.closed && (offer.sender == seat || offer.recipient == seat)) {
                pending.put(new JSONObject().put("id", id).put("summary", offer.summary(session))
                        .put("incoming", offer.recipient == seat));
            }
        }
        response.put("offers", pending);
        return response;
    }

    static JSONObject status(String message) {
        JSONObject response = new JSONObject();
        try {
            return response.put("status", message);
        } catch (JSONException impossible) {
            throw new AssertionError(impossible);
        }
    }
}
