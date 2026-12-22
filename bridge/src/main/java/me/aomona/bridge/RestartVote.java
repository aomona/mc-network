package me.aomona.bridge;

import java.util.*;

final class RestartVote {
    private final Set<UUID> yes = new HashSet<>();
    private final Set<UUID> voters = new HashSet<>();
    private final long deadline;
    private int previous = 301;
    final String id;
    final String targets;

    RestartVote(String id, String targets, long now) {
        this.id = id;
        this.targets = targets;
        deadline = now + 300;
    }

    enum Action { NONE, NOTICE, EMPTY, AGREED, TIME }
    record Update(Action action, int seconds, Set<UUID> newcomers) {}

    Update tick(long now, Set<UUID> current) {
        Set<UUID> newcomers = new HashSet<>(current);
        newcomers.removeAll(voters);
        voters.clear();
        voters.addAll(current);
        yes.retainAll(voters);
        int left = (int)Math.max(0, deadline - now);
        Action action = Action.NONE;
        if (current.isEmpty()) action = Action.EMPTY;
        else if (left == 0) action = Action.TIME;
        else if (yes.containsAll(current)) action = Action.AGREED;
        else if (previous > 300 || previous > 60 && left <= 60 || previous > 30 && left <= 30)
            action = Action.NOTICE;
        previous = left;
        return new Update(action, left, newcomers);
    }

    boolean vote(String nonce, UUID player) {
        return id.equals(nonce) && voters.contains(player) && yes.add(player);
    }

    void leave(UUID player) {
        voters.remove(player);
        yes.remove(player);
    }

    String tally() { return yes.size() + "/" + voters.size(); }
}
