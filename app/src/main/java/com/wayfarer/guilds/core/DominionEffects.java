package com.wayfarer.guilds.core;

import java.util.*;

/** Java handlers for the Dominion base game second edition card set. */
final class DominionEffects {
    private DominionEffects() {}

    private static final List<RulesEngine.Option> YES_NO =
            Arrays.asList(new RulesEngine.Option("yes", "Yes"), new RulesEngine.Option("no", "No"));

    static void install(RulesEngine engine) {
        engine.register("merchant", DominionEffects::merchant);
        engine.register("merchantSilver", DominionEffects::merchantSilver);
        engine.register("cellar", DominionEffects::cellar);
        engine.register("vassal", DominionEffects::vassal);
        engine.register("moneylender", DominionEffects::moneylender);
        engine.register("poacher", DominionEffects::poacher);
        engine.register("discardDownTo", DominionEffects::discardDownTo);
        engine.register("bureaucratAttack", DominionEffects::bureaucratAttack);
        engine.register("banditAttack", DominionEffects::banditAttack);
        engine.register("library", DominionEffects::library);
        engine.register("sentry", DominionEffects::sentry);
        engine.register("revealSelf", DominionEffects::revealSelf);
    }

    private static void merchant(RulesEngine.Context c, EffectSpec s) {
        s.keys();
        c.draw(1);
        c.bonus("actions", 1);
    }

    private static void merchantSilver(RulesEngine.Context c, EffectSpec s) {
        s.keys();
        int turn = c.engine().turnCount(c.actor);
        if (c.engine().token(c.actor, "silverTurn") == turn) return;
        c.token("silverTurn", turn - c.engine().token(c.actor, "silverTurn"));
        int merchants = 0;
        for (RulesEngine.Instance card : c.engine().zone(c.actor, RulesEngine.Zone.PLAY)) {
            if (card.card().id.equals("merchant")) merchants++;
        }
        if (merchants > 0) c.bonus("coins", merchants);
    }

    private static void cellar(RulesEngine.Context c, EffectSpec s) {
        s.keys();
        int max = c.engine().zone(c.actor, RulesEngine.Zone.HAND).size();
        if (max == 0) return;
        c.select(RulesEngine.Zone.HAND, RulesEngine.Filter.any(), 0, max, false, cards -> {
            if (cards.isEmpty()) return;
            c.after(() -> c.draw(cards.size()));
            c.moveAll(cards, RulesEngine.Zone.HAND, RulesEngine.Zone.DISCARD, false);
        });
    }

    private static void vassal(RulesEngine.Context c, EffectSpec s) {
        s.keys();
        List<RulesEngine.Instance> top = c.inspectTop(1, true);
        if (top.isEmpty()) return;
        RulesEngine.Instance card = top.get(0);
        if (!card.card().types.contains("action")) {
            c.move(card, RulesEngine.Zone.DECK, RulesEngine.Zone.DISCARD, false);
            return;
        }
        c.choose("Play " + card.card().title + "?", YES_NO, 1, 1, false, ids -> {
            if (ids.get(0).equals("yes")) c.play(card, RulesEngine.Zone.DECK, 1);
            else c.move(card, RulesEngine.Zone.DECK, RulesEngine.Zone.DISCARD, false);
        });
    }

    private static void moneylender(RulesEngine.Context c, EffectSpec s) {
        s.keys();
        List<RulesEngine.Instance> coppers = new ArrayList<>();
        for (RulesEngine.Instance card : c.engine().zone(c.actor, RulesEngine.Zone.HAND)) {
            if (card.card().id.equals("copper")) coppers.add(card);
        }
        if (coppers.isEmpty()) return;
        c.selectCards(coppers, "Trash a Copper for +3 coins?", 0, 1, false, chosen -> {
            if (chosen.isEmpty()) return;
            RulesEngine.Instance card = chosen.get(0);
            c.after(() -> c.bonus("coins", 3));
            c.move(card, RulesEngine.Zone.HAND, RulesEngine.Zone.TRASH, false);
        });
    }

    private static void poacher(RulesEngine.Context c, EffectSpec s) {
        s.keys();
        int count = Math.min(c.engine().emptySupplyPiles(), c.engine().zone(c.actor, RulesEngine.Zone.HAND).size());
        if (count <= 0) return;
        c.select(RulesEngine.Zone.HAND, RulesEngine.Filter.any(), count, count, false,
                cards -> c.moveAll(cards, RulesEngine.Zone.HAND, RulesEngine.Zone.DISCARD, false));
    }

    private static void discardDownTo(RulesEngine.Context c, EffectSpec s) {
        s.keys("count");
        int limit = s.positive("count", 3);
        int excess = c.engine().zone(c.actor, RulesEngine.Zone.HAND).size() - limit;
        if (excess <= 0) return;
        c.select(RulesEngine.Zone.HAND, RulesEngine.Filter.any(), excess, excess, false,
                cards -> c.moveAll(cards, RulesEngine.Zone.HAND, RulesEngine.Zone.DISCARD, false));
    }

    private static void bureaucratAttack(RulesEngine.Context c, EffectSpec s) {
        s.keys();
        List<RulesEngine.Instance> hand = c.engine().zone(c.actor, RulesEngine.Zone.HAND);
        List<RulesEngine.Instance> victories = new ArrayList<>();
        for (RulesEngine.Instance card : hand) {
            if (card.card().types.contains("victory")) victories.add(card);
        }
        if (victories.isEmpty()) {
            c.reveal(hand, true);
            return;
        }
        c.selectCards(victories, "Put a Victory card on top of your deck", 1, 1, false, chosen -> {
            RulesEngine.Instance card = chosen.get(0);
            c.reveal(Collections.singletonList(card), true);
            c.move(card, RulesEngine.Zone.HAND, RulesEngine.Zone.DECK, false);
        });
    }

    private static void banditAttack(RulesEngine.Context c, EffectSpec s) {
        s.keys();
        List<RulesEngine.Instance> top = c.inspectTop(2, true);
        if (top.isEmpty()) return;
        List<RulesEngine.Instance> candidates = new ArrayList<>();
        for (RulesEngine.Instance card : top) {
            if (card.card().types.contains("treasure") && !card.card().id.equals("copper")) candidates.add(card);
        }
        if (candidates.isEmpty()) {
            c.moveAll(top, RulesEngine.Zone.DECK, RulesEngine.Zone.DISCARD, false);
            return;
        }
        if (candidates.size() == 1) {
            trashBanditCard(c, top, candidates.get(0));
            return;
        }
        c.selectCards(candidates, "Trash a revealed Treasure", 1, 1, false,
                chosen -> trashBanditCard(c, top, chosen.get(0)));
    }

    private static void trashBanditCard(RulesEngine.Context c, List<RulesEngine.Instance> top,
                                        RulesEngine.Instance trashed) {
        List<RulesEngine.Instance> rest = new ArrayList<>(top);
        rest.remove(trashed);
        c.move(trashed, RulesEngine.Zone.DECK, RulesEngine.Zone.TRASH, false);
        c.moveAll(rest, RulesEngine.Zone.DECK, RulesEngine.Zone.DISCARD, false);
    }

    private static void library(RulesEngine.Context c, EffectSpec s) {
        s.keys();
        libraryStep(c, new ArrayList<>());
    }

    private static void libraryStep(RulesEngine.Context c, List<RulesEngine.Instance> aside) {
        if (c.engine().zone(c.actor, RulesEngine.Zone.HAND).size() >= 7
                || c.engine().zone(c.actor, RulesEngine.Zone.DECK).isEmpty()
                && c.engine().zone(c.actor, RulesEngine.Zone.DISCARD).isEmpty()) {
            finishLibrary(c, aside);
            return;
        }
        List<RulesEngine.Instance> top = c.inspectTop(1, false);
        if (top.isEmpty()) {
            finishLibrary(c, aside);
            return;
        }
        RulesEngine.Instance card = top.get(0);
        if (!card.card().types.contains("action")) {
            c.move(card, RulesEngine.Zone.DECK, RulesEngine.Zone.HAND, false);
            libraryStep(c, aside);
            return;
        }
        c.choose("Set aside " + card.card().title + "?", YES_NO, 1, 1, false, ids -> {
            if (ids.get(0).equals("yes")) {
                aside.add(card);
                c.move(card, RulesEngine.Zone.DECK, RulesEngine.Zone.SET_ASIDE, false);
            } else {
                c.move(card, RulesEngine.Zone.DECK, RulesEngine.Zone.HAND, false);
            }
            c.after(() -> libraryStep(c, aside));
        });
    }

    private static void finishLibrary(RulesEngine.Context c, List<RulesEngine.Instance> aside) {
        if (!aside.isEmpty()) c.moveAll(new ArrayList<>(aside), RulesEngine.Zone.SET_ASIDE, RulesEngine.Zone.DISCARD, false);
    }

    private static void sentry(RulesEngine.Context c, EffectSpec s) {
        s.keys();
        List<RulesEngine.Instance> top = c.inspectTop(2, false);
        if (top.isEmpty()) return;
        c.selectCards(top, "Trash any number of inspected cards", 0, top.size(), false, trashed -> {
            List<RulesEngine.Instance> remaining = new ArrayList<>(top);
            remaining.removeAll(trashed);
            c.after(() -> sentryDiscard(c, remaining));
            c.moveAll(trashed, RulesEngine.Zone.DECK, RulesEngine.Zone.TRASH, false);
        });
    }

    private static void sentryDiscard(RulesEngine.Context c, List<RulesEngine.Instance> remaining) {
        c.selectCards(remaining, "Discard any number of inspected cards", 0, remaining.size(), false, discarded -> {
            List<RulesEngine.Instance> keep = new ArrayList<>(remaining);
            keep.removeAll(discarded);
            c.after(() -> sentryReorder(c, keep));
            c.moveAll(discarded, RulesEngine.Zone.DECK, RulesEngine.Zone.DISCARD, false);
        });
    }

    private static void sentryReorder(RulesEngine.Context c, List<RulesEngine.Instance> keep) {
        if (keep.isEmpty()) return;
        c.selectCards(keep, "Put the remaining cards on top in any order (first is topmost)",
                keep.size(), keep.size(), true,
                ordered -> c.moveAll(ordered, RulesEngine.Zone.DECK, RulesEngine.Zone.DECK, false));
    }

    private static void revealSelf(RulesEngine.Context c, EffectSpec s) {
        s.keys();
        if (c.source != null) c.reveal(Collections.singletonList(c.source), true);
    }
}
