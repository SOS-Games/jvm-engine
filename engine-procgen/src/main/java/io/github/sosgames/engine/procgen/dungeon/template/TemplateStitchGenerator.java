package io.github.sosgames.engine.procgen.dungeon.template;

import io.github.sosgames.engine.procgen.dungeon.LayoutConfig;
import io.github.sosgames.engine.procgen.dungeon.LayoutGenerator;
import io.github.sosgames.engine.procgen.dungeon.common.Corridor;
import io.github.sosgames.engine.procgen.dungeon.common.Dungeon;
import io.github.sosgames.engine.procgen.dungeon.common.EntranceExitPlacer;
import io.github.sosgames.engine.procgen.dungeon.common.Facing;
import io.github.sosgames.engine.procgen.dungeon.common.Room;
import io.github.sosgames.engine.procgen.dungeon.common.RoomGraph;
import io.github.sosgames.engine.procgen.dungeon.common.SeedStreams;
import io.github.sosgames.engine.procgen.dungeon.common.SeededRandom;
import io.github.sosgames.engine.procgen.dungeon.common.Tile;
import io.github.sosgames.engine.procgen.dungeon.common.TileGrid;
import io.github.sosgames.engine.procgen.dungeon.common.TileLayer;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;

/**
 * Stitches authored room templates together connector to connector. A start template is placed
 * first; its open connectors form a frontier, and each attachment consumes one frontier
 * connector and adds the new template's remaining connectors. Templates are chosen by weight
 * from the configured roles, transformed only as their flags allow, and rejected when they
 * would leave the border margin or overwrite a placed interior. Unpaired optional connectors
 * are sealed (door tiles become walls); an unpaired required connector fails generation.
 * Subroom slots are then resolved recursively inside the placed templates.
 *
 * <p>Every choice is drawn from seeded streams, candidates are visited in template-id order,
 * and the frontier is FIFO, so one seed always produces the same dungeon.
 */
public final class TemplateStitchGenerator implements LayoutGenerator {
    private static final int HARD_DEPTH_CAP = 16;

    private final TemplateStitchConfig stitch;

    public TemplateStitchGenerator(TemplateStitchConfig config) {
        if (config == null) {
            throw new IllegalArgumentException("TemplateStitchConfig is required for the template style");
        }
        if (config.library == null) {
            throw new IllegalArgumentException("TemplateStitchConfig.library is required");
        }
        if (config.startRole == null || config.startRole.isBlank()) {
            throw new IllegalArgumentException("startRole must be non-blank");
        }
        if (config.fillRoles == null || config.fillRoles.isEmpty()) {
            throw new IllegalArgumentException("fillRoles must be non-empty");
        }
        if (config.maxAttemptsPerFrontier < 1) {
            throw new IllegalArgumentException("maxAttemptsPerFrontier must be at least 1");
        }
        if (config.maxSubroomDepth < 0) {
            throw new IllegalArgumentException("maxSubroomDepth must not be negative");
        }
        if (config.placementRules == null) {
            throw new IllegalArgumentException("placementRules must not be null");
        }
        if (Double.isNaN(config.loopDoorChance) || config.loopDoorChance < 0.0
                || config.loopDoorChance > 1.0) {
            throw new IllegalArgumentException("loopDoorChance must be within 0..1");
        }
        this.stitch = config;
    }

    @Override
    public Dungeon generate(LayoutConfig config, long seed) {
        int margin = stitch.borderMargin > 0 ? stitch.borderMargin : config.rockBorder;
        int maxRooms = stitch.maxRooms > 0 ? stitch.maxRooms
                : config.roomCount > 0 ? config.roomCount : Integer.MAX_VALUE;
        int minRooms = Math.max(1, stitch.minRooms);
        int depthCap = Math.min(stitch.maxSubroomDepth, HARD_DEPTH_CAP);

        TileGrid grid = new TileGrid(config.width, config.height);
        for (int i = 0; i < grid.width * grid.height; i++) {
            grid.set(i, Tile.ROCK);
        }
        SeededRandom layoutRng = SeedStreams.forStream(seed, "template-layout", 0);
        SeededRandom subroomRng = SeedStreams.forStream(seed, "template-subrooms", 0);

        List<Placed> placed = new ArrayList<>();
        ArrayDeque<OpenConnector> frontier = new ArrayDeque<>();
        placeStart(grid, config, margin, layoutRng, placed, frontier);

        int fillTarget = stitch.exitRole == null ? maxRooms : Math.max(1, maxRooms - 1);
        fillFrontier(grid, margin, layoutRng, placed, frontier, fillTarget);
        if (stitch.exitRole != null && !hasRole(placed, stitch.exitRole)) {
            attachExit(grid, margin, layoutRng, placed, frontier);
        }
        if (placed.size() < maxRooms) {
            fillFrontier(grid, margin, layoutRng, placed, frontier, maxRooms);
        }
        checkRequired(placed);
        if (stitch.sealUnusedConnectors) {
            seal(grid, placed);
        }
        for (Placed room : placed) {
            room.hasSubroom = resolveSlots(grid, room.template, room.x, room.y, 0, depthCap, subroomRng);
        }
        if (stitch.centerResult) {
            grid = centerPlaced(grid, margin, placed);
        }
        if (stitch.loopDoorChance > 0) {
            addLoopDoors(grid, placed, stitch.loopDoorChance,
                    SeedStreams.forStream(seed, "template-loop-doors", 0));
        }

        List<Room> rooms = new ArrayList<>(placed.size());
        for (int i = 0; i < placed.size(); i++) {
            Placed p = placed.get(i);
            Set<String> tags = new LinkedHashSet<>(p.template.roles);
            if (p.hasSubroom) {
                tags.add("subroom");
            }
            rooms.add(new Room(i, p.x, p.y, p.template.width, p.template.height, false, false, tags));
        }

        List<Corridor> corridors = new ArrayList<>();
        RoomGraph graph = RoomGraph.derive(grid, rooms);
        if (stitch.connectDisjointFallback && rooms.size() >= 2 && rooms.size() < minRooms) {
            graph = bridgeDisconnected(grid, rooms, corridors, graph);
        }
        int[] stairs = EntranceExitPlacer.place(grid, rooms, graph, stitch.placementRules);
        return new Dungeon(seed, config, grid, List.copyOf(rooms), List.copyOf(corridors), graph,
                stairs[0], stairs[1]);
    }

    /**
     * Shifts every placed room (and the floor, obstacle, ceiling, and flag values under them)
     * so the placed bounding box is centred in the border region. Returns the original grid
     * untouched when the box already sits centred, spans the whole region, or shifting would
     * clip the grid.
     */
    /**
     * Knocks at most one loop door per pair of placed rooms: a wall cell with open floor of
     * both rooms on opposite sides, converted to a door with the configured probability.
     * Protected cells, obstacle cells, doors, and non-wall cells are never converted.
     */
    private static void addLoopDoors(TileGrid grid, List<Placed> placed, double chance, SeededRandom rng) {
        for (int i = 0; i < placed.size(); i++) {
            for (int j = i + 1; j < placed.size(); j++) {
                List<Integer> candidates = loopDoorCandidates(grid, placed.get(i), placed.get(j));
                if (!candidates.isEmpty() && rng.nextDouble() < chance) {
                    grid.set(candidates.get(rng.nextInt(candidates.size())), Tile.DOOR);
                }
            }
        }
    }

    private static List<Integer> loopDoorCandidates(TileGrid grid, Placed a, Placed b) {
        int minX = Math.min(a.x, b.x) - 1;
        int minY = Math.min(a.y, b.y) - 1;
        int maxX = Math.max(a.x + a.template.width, b.x + b.template.width);
        int maxY = Math.max(a.y + a.template.height, b.y + b.template.height);
        List<Integer> candidates = new ArrayList<>();
        for (int y = minY; y < maxY; y++) {
            for (int x = minX; x < maxX; x++) {
                if (!grid.inBounds(x, y) || grid.get(x, y) != Tile.WALL) {
                    continue;
                }
                if (grid.hasFlag(x, y, TileGrid.FLAG_PROTECTED)
                        || grid.getLayer(TileLayer.OBSTACLE, x, y) != TileGrid.EMPTY_LAYER) {
                    continue;
                }
                boolean horizontal = (floorOf(grid, a, x - 1, y) && floorOf(grid, b, x + 1, y))
                        || (floorOf(grid, b, x - 1, y) && floorOf(grid, a, x + 1, y));
                boolean vertical = (floorOf(grid, a, x, y - 1) && floorOf(grid, b, x, y + 1))
                        || (floorOf(grid, b, x, y - 1) && floorOf(grid, a, x, y + 1));
                if (horizontal || vertical) {
                    candidates.add(grid.index(x, y));
                }
            }
        }
        return candidates;
    }

    private static boolean floorOf(TileGrid grid, Placed room, int x, int y) {
        if (x < room.x || x >= room.x + room.template.width
                || y < room.y || y >= room.y + room.template.height || !grid.inBounds(x, y)) {
            return false;
        }
        Tile tile = grid.get(x, y);
        return tile == Tile.ROOM_FLOOR || tile == Tile.CORRIDOR_FLOOR;
    }

    private static TileGrid centerPlaced(TileGrid grid, int margin, List<Placed> placed) {
        if (placed.isEmpty()) {
            return grid;
        }
        int minX = Integer.MAX_VALUE;
        int minY = Integer.MAX_VALUE;
        int maxX = Integer.MIN_VALUE;
        int maxY = Integer.MIN_VALUE;
        for (Placed room : placed) {
            minX = Math.min(minX, room.x);
            minY = Math.min(minY, room.y);
            maxX = Math.max(maxX, room.x + room.template.width);
            maxY = Math.max(maxY, room.y + room.template.height);
        }
        int regionW = grid.width - 2 * margin;
        int regionH = grid.height - 2 * margin;
        int dx = maxX - minX >= regionW ? 0 : margin + (regionW - (maxX - minX)) / 2 - minX;
        int dy = maxY - minY >= regionH ? 0 : margin + (regionH - (maxY - minY)) / 2 - minY;
        if (dx == 0 && dy == 0) {
            return grid;
        }
        if (minX + dx < 0 || minY + dy < 0 || maxX + dx > grid.width || maxY + dy > grid.height) {
            return grid;
        }
        TileGrid shifted = new TileGrid(grid.width, grid.height);
        for (int i = 0; i < shifted.width * shifted.height; i++) {
            shifted.set(i, Tile.ROCK);
        }
        for (int y = 0; y < grid.height; y++) {
            for (int x = 0; x < grid.width; x++) {
                int nx = x + dx;
                int ny = y + dy;
                if (!shifted.inBounds(nx, ny)) {
                    continue;
                }
                int from = grid.index(x, y);
                int to = shifted.index(nx, ny);
                shifted.set(to, grid.get(from));
                byte obstacle = grid.getLayer(TileLayer.OBSTACLE, from);
                if (obstacle != TileGrid.EMPTY_LAYER) {
                    shifted.setLayer(TileLayer.OBSTACLE, to, obstacle);
                }
                byte ceiling = grid.getLayer(TileLayer.CEILING, from);
                if (ceiling != TileGrid.EMPTY_LAYER) {
                    shifted.setLayer(TileLayer.CEILING, to, ceiling);
                }
                int flags = grid.getFlags(from);
                if (flags != 0) {
                    shifted.addFlags(to, flags);
                }
            }
        }
        for (Placed room : placed) {
            room.x += dx;
            room.y += dy;
        }
        return shifted;
    }

    private void placeStart(TileGrid grid, LayoutConfig config, int margin, SeededRandom rng,
            List<Placed> placed, ArrayDeque<OpenConnector> frontier) {
        List<RoomTemplate> candidates = stitch.library.byRole(stitch.startRole);
        if (candidates.isEmpty()) {
            throw new IllegalArgumentException(
                    "no template carries the start role '" + stitch.startRole + "'");
        }
        for (int attempt = 0; attempt < stitch.maxAttemptsPerFrontier; attempt++) {
            RoomTemplate template = pickWeighted(candidates, rng);
            RoomTemplate variant = randomVariant(template, rng);
            int[] origin = stitch.centerStart ? centeredOrigin(grid, margin, variant) : null;
            if (origin == null || !canPlace(grid, margin, variant, origin[0], origin[1], Set.of())) {
                origin = randomOrigin(grid, margin, variant, rng);
            }
            if (origin != null && canPlace(grid, margin, variant, origin[0], origin[1], Set.of())) {
                commit(grid, variant, origin[0], origin[1], placed, frontier, -1, null);
                return;
            }
        }
        for (RoomTemplate template : candidates) {
            for (RoomTemplate variant : allVariants(template)) {
                int[] origin = firstFitOrigin(grid, margin, variant);
                if (origin != null) {
                    commit(grid, variant, origin[0], origin[1], placed, frontier, -1, null);
                    return;
                }
            }
        }
        throw new IllegalArgumentException("no '" + stitch.startRole
                + "' template fits a " + config.width + "x" + config.height + " grid at margin " + margin);
    }

    /**
     * Picks the next frontier connector for balanced spread: connectors widening the shorter
     * bounding-box axis first, then closest to the grid centre, then FIFO insertion order.
     * Falls back to a plain poll when no unpaired connector is open.
     */
    private static OpenConnector pollBalanced(TileGrid grid, ArrayDeque<OpenConnector> frontier,
            List<Placed> placed) {
        int minX = Integer.MAX_VALUE;
        int minY = Integer.MAX_VALUE;
        int maxX = Integer.MIN_VALUE;
        int maxY = Integer.MIN_VALUE;
        for (Placed room : placed) {
            minX = Math.min(minX, room.x);
            minY = Math.min(minY, room.y);
            maxX = Math.max(maxX, room.x + room.template.width);
            maxY = Math.max(maxY, room.y + room.template.height);
        }
        boolean preferHorizontal = maxX - minX <= maxY - minY;
        int centerX = grid.width / 2;
        int centerY = grid.height / 2;
        OpenConnector best = null;
        boolean bestPreferred = false;
        int bestDistance = Integer.MAX_VALUE;
        for (OpenConnector open : frontier) {
            if (open.paired) {
                continue;
            }
            boolean horizontal = open.connector.edge == Facing.E || open.connector.edge == Facing.W;
            boolean preferred = horizontal == preferHorizontal;
            int[] cell = seamFirstCell(grid, open);
            int distance = Math.abs(cell[0] - centerX) + Math.abs(cell[1] - centerY);
            if (best == null || (preferred && !bestPreferred)
                    || (preferred == bestPreferred && distance < bestDistance)) {
                best = open;
                bestPreferred = preferred;
                bestDistance = distance;
            }
        }
        if (best == null) {
            return frontier.poll();
        }
        frontier.remove(best);
        return best;
    }

    private void fillFrontier(TileGrid grid, int margin, SeededRandom rng, List<Placed> placed,
            ArrayDeque<OpenConnector> frontier, int targetRooms) {
        List<RoomTemplate> pool = poolForRoles(stitch.fillRoles);
        while (!frontier.isEmpty() && placed.size() < targetRooms) {
            OpenConnector open = stitch.balanceSpread
                    ? pollBalanced(grid, frontier, placed) : frontier.poll();
            if (open.paired) {
                continue;
            }
            if (!tryAttach(grid, margin, rng, placed, frontier, open, pool)) {
                if (open.connector.required) {
                    throw new IllegalStateException("required connector '" + open.connector.id
                            + "' of template '" + open.owner.template.id + "' could not be paired");
                }
            }
        }
    }

    private void attachExit(TileGrid grid, int margin, SeededRandom rng, List<Placed> placed,
            ArrayDeque<OpenConnector> frontier) {
        List<RoomTemplate> pool = stitch.library.byRole(stitch.exitRole);
        if (pool.isEmpty()) {
            return;
        }
        for (OpenConnector open : List.copyOf(frontier)) {
            if (!open.paired && tryAttach(grid, margin, rng, placed, frontier, open, pool)) {
                frontier.remove(open);
                return;
            }
        }
    }

    private static boolean hasRole(List<Placed> placed, String role) {
        for (Placed p : placed) {
            if (p.template.hasRole(role)) {
                return true;
            }
        }
        return false;
    }

    private boolean tryAttach(TileGrid grid, int margin, SeededRandom rng, List<Placed> placed,
            ArrayDeque<OpenConnector> frontier, OpenConnector open, List<RoomTemplate> pool) {
        if (pool.isEmpty()) {
            return false;
        }
        for (int attempt = 0; attempt < stitch.maxAttemptsPerFrontier; attempt++) {
            RoomTemplate template = pickWeighted(pool, rng);
            RoomTemplate variant = randomVariant(template, rng);
            int connectorIndex = compatibleConnector(variant, open.connector);
            if (connectorIndex < 0) {
                continue;
            }
            int[] origin = originFor(grid, open, variant, variant.connectors.get(connectorIndex));
            if (origin != null && canPlace(grid, margin, variant, origin[0], origin[1],
                    seamIntersection(grid, open.owner, variant, origin[0], origin[1]))) {
                commit(grid, variant, origin[0], origin[1], placed, frontier, connectorIndex, open);
                return true;
            }
        }
        for (RoomTemplate template : pool) {
            for (RoomTemplate variant : allVariants(template)) {
                int connectorIndex = compatibleConnector(variant, open.connector);
                if (connectorIndex < 0) {
                    continue;
                }
                int[] origin = originFor(grid, open, variant, variant.connectors.get(connectorIndex));
                if (origin != null && canPlace(grid, margin, variant, origin[0], origin[1],
                        seamIntersection(grid, open.owner, variant, origin[0], origin[1]))) {
                    commit(grid, variant, origin[0], origin[1], placed, frontier, connectorIndex, open);
                    return true;
                }
            }
        }
        return false;
    }

    private static int compatibleConnector(RoomTemplate variant, TemplateConnector needed) {
        Facing wanted = needed.oppositeEdge();
        for (int i = 0; i < variant.connectors.size(); i++) {
            TemplateConnector c = variant.connectors.get(i);
            if (c.edge == wanted && c.width == needed.width
                    && TemplateConnector.groupsCompatible(c.group, needed.group)) {
                return i;
            }
        }
        return -1;
    }

    private static int[] originFor(TileGrid grid, OpenConnector open, RoomTemplate variant,
            TemplateConnector connector) {
        int[] anchor = seamFirstCell(grid, open);
        int[] first = connector.firstCell(variant.width, variant.height);
        return new int[] {anchor[0] - first[0], anchor[1] - first[1]};
    }

    private static int[] seamFirstCell(TileGrid grid, OpenConnector open) {
        int[][] cells = open.connector.cells(open.owner.template.width, open.owner.template.height);
        return new int[] {open.owner.x + cells[0][0], open.owner.y + cells[0][1]};
    }

    /** Cells where the candidate footprint overlaps the frontier owner's footprint: the shared wall seam. */
    private static Set<Integer> seamIntersection(TileGrid grid, Placed owner, RoomTemplate variant,
            int ox, int oy) {
        Set<Integer> seam = new HashSet<>();
        int x0 = Math.max(owner.x, ox);
        int x1 = Math.min(owner.x + owner.template.width, ox + variant.width);
        int y0 = Math.max(owner.y, oy);
        int y1 = Math.min(owner.y + owner.template.height, oy + variant.height);
        for (int y = y0; y < y1; y++) {
            for (int x = x0; x < x1; x++) {
                if (grid.inBounds(x, y)) {
                    seam.add(grid.index(x, y));
                }
            }
        }
        return seam;
    }

    private static Placed commit(TileGrid grid, RoomTemplate variant, int ox, int oy,
            List<Placed> placed, ArrayDeque<OpenConnector> frontier, int pairedConnectorIndex,
            OpenConnector pairedWith) {
        blit(grid, variant, ox, oy);
        Placed placedRoom = new Placed(variant, ox, oy);
        placed.add(placedRoom);
        for (int i = 0; i < variant.connectors.size(); i++) {
            OpenConnector open = new OpenConnector(placedRoom, variant.connectors.get(i));
            placedRoom.opens.add(open);
            if (i == pairedConnectorIndex) {
                open.paired = true;
            } else {
                frontier.add(open);
            }
        }
        if (pairedWith != null) {
            pairedWith.paired = true;
        }
        return placedRoom;
    }

    private static boolean canPlace(TileGrid grid, int margin, RoomTemplate variant, int ox, int oy,
            Set<Integer> seam) {
        if (ox < margin || oy < margin
                || ox + variant.width > grid.width - margin
                || oy + variant.height > grid.height - margin) {
            return false;
        }
        for (int y = 0; y < variant.height; y++) {
            for (int x = 0; x < variant.width; x++) {
                int index = grid.index(ox + x, oy + y);
                if (grid.get(index) != Tile.ROCK && !seam.contains(index)) {
                    return false;
                }
            }
        }
        return true;
    }

    private static void checkRequired(List<Placed> placed) {
        for (Placed p : placed) {
            for (OpenConnector open : p.opens) {
                if (!open.paired && open.connector.required) {
                    throw new IllegalStateException("required connector '" + open.connector.id
                            + "' of template '" + p.template.id + "' could not be paired");
                }
            }
        }
    }

    private static void seal(TileGrid grid, List<Placed> placed) {
        for (Placed p : placed) {
            for (OpenConnector open : p.opens) {
                if (open.paired) {
                    continue;
                }
                for (int[] cell : open.connector.cells(p.template.width, p.template.height)) {
                    int x = p.x + cell[0];
                    int y = p.y + cell[1];
                    if (grid.inBounds(x, y) && grid.get(x, y) == Tile.DOOR) {
                        grid.set(x, y, Tile.WALL);
                    }
                }
            }
        }
    }

    private boolean resolveSlots(TileGrid grid, RoomTemplate template, int ox, int oy, int depth,
            int depthCap, SeededRandom rng) {
        if (depth >= depthCap) {
            return false;
        }
        boolean any = false;
        for (SubroomSlot slot : template.subroomSlots) {
            any |= resolveSlot(grid, slot, ox + slot.x, oy + slot.y, depth, depthCap, rng);
        }
        return any;
    }

    private boolean resolveSlot(TileGrid grid, SubroomSlot slot, int sx, int sy, int depth,
            int depthCap, SeededRandom rng) {
        RoomTemplate child = null;
        int childX = sx;
        int childY = sy;
        List<RoomTemplate> candidates = stitch.library.byRole(slot.role);
        for (int attempt = 0; attempt < stitch.maxAttemptsPerFrontier && child == null; attempt++) {
            if (candidates.isEmpty()) {
                break;
            }
            RoomTemplate template = pickWeighted(candidates, rng);
            RoomTemplate variant = randomVariantForSlot(template, slot, rng);
            if (variant.width <= slot.width && variant.height <= slot.height) {
                child = variant;
            }
        }
        if (child == null) {
            for (RoomTemplate template : candidates) {
                for (RoomTemplate variant : allVariants(template)) {
                    if (variant.width <= slot.width && variant.height <= slot.height) {
                        child = variant;
                        break;
                    }
                }
                if (child != null) {
                    break;
                }
            }
        }
        if (child == null) {
            if (!slot.optional) {
                throw new IllegalStateException("no template fits required subroom slot '"
                        + slot.id + "' (role '" + slot.role + "', " + slot.width + "x" + slot.height + ")");
            }
            return false;
        }
        blit(grid, child, childX, childY);
        resolveSlots(grid, child, childX, childY, depth + 1, depthCap, rng);
        return true;
    }

    private static void blit(TileGrid grid, RoomTemplate template, int ox, int oy) {
        boolean hasObstacleRows = !template.obstacleRows.isEmpty();
        boolean hasCeilingRows = !template.ceilingRows.isEmpty();
        boolean hasFlagRows = !template.flagRows.isEmpty();
        for (int y = 0; y < template.height; y++) {
            for (int x = 0; x < template.width; x++) {
                RoomTemplate.CellLegend base = template.legend.get(template.rows.get(y).charAt(x));
                int gx = ox + x;
                int gy = oy + y;
                grid.set(gx, gy, base.floor());
                Byte obstacle = hasObstacleRows
                        ? orEmpty(template.legend.get(template.obstacleRows.get(y).charAt(x)).obstacle())
                        : base.obstacle();
                if (obstacle != null) {
                    grid.setLayer(TileLayer.OBSTACLE, gx, gy, obstacle);
                }
                Byte ceiling = hasCeilingRows
                        ? orEmpty(template.legend.get(template.ceilingRows.get(y).charAt(x)).ceiling())
                        : base.ceiling();
                if (ceiling != null) {
                    grid.setLayer(TileLayer.CEILING, gx, gy, ceiling);
                }
                int flags = base.flags();
                if (hasFlagRows) {
                    flags |= template.legend.get(template.flagRows.get(y).charAt(x)).flags();
                }
                if (flags != 0) {
                    grid.addFlags(gx, gy, flags);
                }
            }
        }
    }

    private static Byte orEmpty(Byte value) {
        return value == null ? TileGrid.EMPTY_LAYER : value;
    }

    private static RoomGraph bridgeDisconnected(TileGrid grid, List<Room> rooms,
            List<Corridor> corridors, RoomGraph graph) {
        RoomGraph current = graph;
        for (int guard = 0; guard < rooms.size(); guard++) {
            int bestFrom = -1;
            int bestTo = -1;
            int bestDist = Integer.MAX_VALUE;
            for (int i = 0; i < rooms.size(); i++) {
                if (current.hops(0, i) < 0) {
                    continue;
                }
                for (int j = 0; j < rooms.size(); j++) {
                    if (current.hops(0, j) >= 0) {
                        continue;
                    }
                    Room a = rooms.get(i);
                    Room b = rooms.get(j);
                    int dist = Math.abs(a.centerX - b.centerX) + Math.abs(a.centerY - b.centerY);
                    if (dist < bestDist || dist == bestDist && (i < bestFrom || i == bestFrom && j < bestTo)) {
                        bestDist = dist;
                        bestFrom = i;
                        bestTo = j;
                    }
                }
            }
            if (bestTo < 0) {
                break;
            }
            Room a = rooms.get(bestFrom);
            Room b = rooms.get(bestTo);
            List<Integer> path = new ArrayList<>();
            int x = a.centerX;
            int y = a.centerY;
            path.add(grid.index(x, y));
            while (x != b.centerX) {
                x += Integer.signum(b.centerX - x);
                carveBridgeCell(grid, x, y);
                path.add(grid.index(x, y));
            }
            while (y != b.centerY) {
                y += Integer.signum(b.centerY - y);
                carveBridgeCell(grid, x, y);
                path.add(grid.index(x, y));
            }
            int[] cells = new int[path.size()];
            for (int i = 0; i < path.size(); i++) {
                cells[i] = path.get(i);
            }
            corridors.add(new Corridor(corridors.size(), bestFrom, bestTo, cells, Corridor.Kind.REPAIR));
            current = RoomGraph.derive(grid, rooms);
        }
        return current;
    }

    private static void carveBridgeCell(TileGrid grid, int x, int y) {
        Tile tile = grid.get(x, y);
        if (tile == Tile.ROCK || tile == Tile.WALL) {
            grid.set(x, y, Tile.CORRIDOR_FLOOR);
        }
    }

    private List<RoomTemplate> poolForRoles(List<String> roles) {
        List<RoomTemplate> pool = new ArrayList<>();
        for (RoomTemplate template : stitch.library.templates()) {
            for (String role : roles) {
                if (template.hasRole(role)) {
                    pool.add(template);
                    break;
                }
            }
        }
        return pool;
    }

    private static RoomTemplate pickWeighted(List<RoomTemplate> candidates, SeededRandom rng) {
        double total = 0;
        for (RoomTemplate template : candidates) {
            total += template.weight;
        }
        double roll = rng.nextDouble() * total;
        double seen = 0;
        for (RoomTemplate template : candidates) {
            seen += template.weight;
            if (roll < seen) {
                return template;
            }
        }
        return candidates.get(candidates.size() - 1);
    }

    private static RoomTemplate randomVariant(RoomTemplate template, SeededRandom rng) {
        int rotations = template.allowRotate ? rng.nextInt(4) : 0;
        boolean flipH = template.allowMirror && rng.nextInt(2) == 1;
        boolean flipV = template.allowMirror && rng.nextInt(2) == 1;
        return TemplateTransform.transform(template, rotations, flipH, flipV);
    }

    private static RoomTemplate randomVariantForSlot(RoomTemplate template, SubroomSlot slot,
            SeededRandom rng) {
        int rotations = template.allowRotate && slot.allowRotate ? rng.nextInt(4) : 0;
        boolean flipH = template.allowMirror && slot.allowMirror && rng.nextInt(2) == 1;
        boolean flipV = template.allowMirror && slot.allowMirror && rng.nextInt(2) == 1;
        return TemplateTransform.transform(template, rotations, flipH, flipV);
    }

    private static List<RoomTemplate> allVariants(RoomTemplate template) {
        List<RoomTemplate> out = new ArrayList<>();
        int rotations = template.allowRotate ? 4 : 1;
        boolean[][] flips = template.allowMirror
                ? new boolean[][] {{false, false}, {true, false}, {false, true}, {true, true}}
                : new boolean[][] {{false, false}};
        for (int r = 0; r < rotations; r++) {
            for (boolean[] flip : flips) {
                out.add(TemplateTransform.transform(template, r, flip[0], flip[1]));
            }
        }
        return out;
    }

    private static int[] centeredOrigin(TileGrid grid, int margin, RoomTemplate variant) {
        if (variant.width > grid.width - 2 * margin || variant.height > grid.height - 2 * margin) {
            return null;
        }
        int x = Math.max(margin, Math.min(grid.width - margin - variant.width,
                (grid.width - variant.width) / 2));
        int y = Math.max(margin, Math.min(grid.height - margin - variant.height,
                (grid.height - variant.height) / 2));
        return new int[] {x, y};
    }

    private static int[] randomOrigin(TileGrid grid, int margin, RoomTemplate variant, SeededRandom rng) {
        int maxX = grid.width - margin - variant.width;
        int maxY = grid.height - margin - variant.height;
        if (maxX < margin || maxY < margin) {
            return null;
        }
        int x = margin + rng.nextInt(maxX - margin + 1);
        int y = margin + rng.nextInt(maxY - margin + 1);
        return new int[] {x, y};
    }

    private static int[] firstFitOrigin(TileGrid grid, int margin, RoomTemplate variant) {
        for (int y = margin; y + variant.height <= grid.height - margin; y++) {
            for (int x = margin; x + variant.width <= grid.width - margin; x++) {
                if (canPlace(grid, margin, variant, x, y, Set.of())) {
                    return new int[] {x, y};
                }
            }
        }
        return null;
    }

    private static final class Placed {
        final RoomTemplate template;
        int x;
        int y;
        boolean hasSubroom;
        final List<OpenConnector> opens = new ArrayList<>();

        Placed(RoomTemplate template, int x, int y) {
            this.template = template;
            this.x = x;
            this.y = y;
        }
    }

    private static final class OpenConnector {
        final Placed owner;
        final TemplateConnector connector;
        boolean paired;

        OpenConnector(Placed owner, TemplateConnector connector) {
            this.owner = owner;
            this.connector = connector;
        }
    }
}
