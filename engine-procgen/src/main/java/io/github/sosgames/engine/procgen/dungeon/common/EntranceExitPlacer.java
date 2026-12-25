package io.github.sosgames.engine.procgen.dungeon.common;

import java.util.ArrayList;
import java.util.List;

/**
 * Shared start/exit placement for every layout style. Up stairs go in the first open room.
 * Down stairs go in the open room furthest from them along the room graph, subject to the
 * {@link PlacementRules} constraints. Locked and secret rooms are skipped, as is any room
 * carrying an excluded tag. The stair cell needs a square of open floor around it (3×3 by
 * default) so an arrival is not jammed against a wall. With default rules this reproduces the
 * original stair placement exactly.
 */
public final class EntranceExitPlacer {
    private EntranceExitPlacer() {
    }

    public static int[] place(TileGrid grid, List<Room> rooms, RoomGraph graph) {
        return place(grid, rooms, graph, PlacementRules.defaults());
    }

    /** Places {@code STAIRS_UP} and {@code STAIRS_DOWN} on the grid. Returns {@code {up, down}} cell indices, -1 when none. */
    public static int[] place(TileGrid grid, List<Room> rooms, RoomGraph graph, PlacementRules rules) {
        int upRoom = -1;
        for (Room room : rooms) {
            if (excluded(room, rules.excludedStartTags)) {
                continue;
            }
            if (site(grid, room, rules) >= 0) {
                upRoom = room.id;
                break;
            }
        }
        if (upRoom < 0) {
            return new int[] {-1, -1};
        }
        Room upRoomObj = rooms.get(upRoom);
        int up = site(grid, upRoomObj, rules);

        List<Candidate> pool = new ArrayList<>();
        for (Room room : rooms) {
            if (room.id == upRoom || excluded(room, rules.excludedExitTags)) {
                continue;
            }
            int siteCell = site(grid, room, rules);
            if (siteCell < 0) {
                continue;
            }
            pool.add(new Candidate(room, siteCell, graph.hops(upRoom, room.id)));
        }
        if (rules.minGraphHops > 0) {
            List<Candidate> far = new ArrayList<>();
            for (Candidate candidate : pool) {
                if (candidate.hops >= rules.minGraphHops) {
                    far.add(candidate);
                }
            }
            if (!far.isEmpty()) {
                pool = far;
            }
        }
        if (rules.requireOppositeQuadrant) {
            List<Candidate> opposite = new ArrayList<>();
            for (Candidate candidate : pool) {
                if (isOppositeQuadrant(grid, upRoomObj, candidate.room)) {
                    opposite.add(candidate);
                }
            }
            if (!opposite.isEmpty()) {
                pool = opposite;
            }
        }
        if (rules.preferredExitTag != null) {
            List<Candidate> tagged = new ArrayList<>();
            for (Candidate candidate : pool) {
                if (candidate.room.hasTag(rules.preferredExitTag)) {
                    tagged.add(candidate);
                }
            }
            if (!tagged.isEmpty()) {
                pool = tagged;
            }
        }
        Candidate bestCandidate = null;
        int best = -1;
        for (Candidate candidate : pool) {
            if (candidate.hops > best) {
                best = candidate.hops;
                bestCandidate = candidate;
            }
        }
        int down;
        if (bestCandidate != null) {
            down = bestCandidate.siteCell;
        } else if (rules.allowSameRoomFallback) {
            down = otherSite(grid, upRoomObj, up, rules);
        } else {
            down = -1;
        }
        grid.set(up, Tile.STAIRS_UP);
        if (down >= 0 && down != up) {
            grid.set(down, Tile.STAIRS_DOWN);
        } else {
            down = -1;
        }
        return new int[] {up, down};
    }

    private static boolean excluded(Room room, java.util.Set<String> tags) {
        for (String tag : tags) {
            if (room.hasTag(tag)) {
                return true;
            }
        }
        return false;
    }

    private static boolean isOppositeQuadrant(TileGrid grid, Room start, Room candidate) {
        int startX = start.centerX * 2 < grid.width ? -1 : 1;
        int startY = start.centerY * 2 < grid.height ? -1 : 1;
        int candX = candidate.centerX * 2 < grid.width ? -1 : 1;
        int candY = candidate.centerY * 2 < grid.height ? -1 : 1;
        return candX != startX && candY != startY;
    }

    private static int site(TileGrid grid, Room room, PlacementRules rules) {
        if (room.secret || room.locked) {
            return -1;
        }
        int r = rules.clearanceRadius;
        for (int y = room.y + r; y < room.y + room.height - r; y++) {
            for (int x = room.x + r; x < room.x + room.width - r; x++) {
                if (insideBorder(grid, x, y, rules.borderBuffer) && openBlock(grid, room, x, y, r)) {
                    return grid.index(x, y);
                }
            }
        }
        return -1;
    }

    private static int otherSite(TileGrid grid, Room room, int used, PlacementRules rules) {
        int r = rules.clearanceRadius;
        for (int y = room.y + r; y < room.y + room.height - r; y++) {
            for (int x = room.x + r; x < room.x + room.width - r; x++) {
                int index = grid.index(x, y);
                if (index != used && insideBorder(grid, x, y, rules.borderBuffer)
                        && openBlock(grid, room, x, y, r)) {
                    return index;
                }
            }
        }
        return -1;
    }

    static boolean insideBorder(TileGrid grid, int x, int y, int buffer) {
        return x >= buffer && y >= buffer && x < grid.width - buffer && y < grid.height - buffer;
    }

    private static boolean openBlock(TileGrid grid, Room room, int x, int y, int r) {
        for (int dy = -r; dy <= r; dy++) {
            for (int dx = -r; dx <= r; dx++) {
                int nx = x + dx;
                int ny = y + dy;
                if (!room.contains(nx, ny)) {
                    return false;
                }
                if (!grid.get(nx, ny).isOpen()) {
                    return false;
                }
            }
        }
        return true;
    }

    private record Candidate(Room room, int siteCell, int hops) {
    }
}
