package com.mcm.games.hungergames;

import org.yaml.snakeyaml.LoaderOptions;
import org.yaml.snakeyaml.Yaml;
import org.yaml.snakeyaml.constructor.SafeConstructor;

import java.io.File;
import java.io.IOException;
import java.io.InputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.logging.Logger;
import java.util.regex.Pattern;

/**
 * Discovers and safely parses imported Survival Games worlds from plugins/McmSurvivalGames/worlds/<id>/map.yml.
 */
public final class ImportedSgLoader {
    private static final Pattern VALID_ID = Pattern.compile("^[a-z0-9_]{1,32}$");
    private static final Pattern VALID_REPO_WORLD = Pattern.compile("^[a-zA-Z0-9_-]{1,64}$");

    private ImportedSgLoader() {}

    public static Map<String, ImportedSgWorld> loadAll(File worldsDir, Logger logger) {
        File serverRoot = inferServerRoot(worldsDir);
        return loadAll(worldsDir, serverRoot, logger);
    }

    public static Map<String, ImportedSgWorld> loadAll(File worldsDir, File serverRoot, Logger logger) {
        if (worldsDir == null || !worldsDir.isDirectory()) {
            return Collections.emptyMap();
        }
        File[] children = worldsDir.listFiles(File::isDirectory);
        if (children == null || children.length == 0) {
            return Collections.emptyMap();
        }

        List<File> dirs = new ArrayList<>(List.of(children));
        dirs.sort(Comparator.comparing(File::getName));

        Yaml yaml = new Yaml(new SafeConstructor(new LoaderOptions()));
        Map<String, ImportedSgWorld> loaded = new LinkedHashMap<>();
        Path rootPath = serverRoot != null ? serverRoot.toPath().toAbsolutePath().normalize() : null;

        for (File dir : dirs) {
            File mapYml = new File(dir, "map.yml");
            if (!mapYml.isFile()) {
                continue;
            }
            try {
                ImportedSgWorld world = parseOne(dir.toPath().toAbsolutePath().normalize(), mapYml.toPath(), rootPath, yaml, logger);
                if (world != null) {
                    if (loaded.containsKey(world.id())) {
                        logWarn(logger, "Duplicate imported SG map id '" + world.id() + "' in " + mapYml + "; skipping.");
                    } else {
                        loaded.put(world.id(), world);
                    }
                }
            } catch (Exception ex) {
                logWarn(logger, "Failed to load imported SG map from " + mapYml + ": " + ex.getMessage());
            }
        }
        return Collections.unmodifiableMap(loaded);
    }

    private static ImportedSgWorld parseOne(
            Path mapDir,
            Path mapYml,
            Path serverRoot,
            Yaml yaml,
            Logger logger
    ) throws IOException {
        Object raw;
        try (InputStream in = Files.newInputStream(mapYml)) {
            raw = yaml.load(in);
        }
        if (!(raw instanceof Map<?, ?> map)) {
            logWarn(logger, "map.yml is not a YAML mapping: " + mapYml);
            return null;
        }

        String id = asString(map.get("id"));
        if (id == null || !VALID_ID.matcher(id).matches()) {
            logWarn(logger, "Invalid or missing map id in " + mapYml + " (must match [a-z0-9_]{1,32})");
            return null;
        }

        String name = asString(map.get("name"));
        if (name == null || name.isBlank()) {
            name = id;
        }

        Object centerObj = map.get("center");
        if (!(centerObj instanceof List<?> centerList) || centerList.size() != 3) {
            logWarn(logger, "Invalid or missing 'center: [x, y, z]' in " + mapYml);
            return null;
        }
        Integer cx = asInt(centerList.get(0));
        Integer cy = asInt(centerList.get(1));
        Integer cz = asInt(centerList.get(2));
        if (cx == null || cy == null || cz == null) {
            logWarn(logger, "Non-numeric center coordinates in " + mapYml);
            return null;
        }

        Integer radiusObj = asInt(map.get("radius"));
        int radius = radiusObj != null ? Math.max(32, Math.min(1000, radiusObj)) : 220;

        boolean boat = Boolean.TRUE.equals(map.get("boat"));
        Integer minYObj = asInt(map.get("min_y"));
        Integer maxYObj = asInt(map.get("max_y"));
        int minY = minYObj != null ? minYObj : 1;
        int maxY = maxYObj != null ? maxYObj : 200;

        Path templateDir = mapDir;
        String repoWorld = asString(map.get("repo_world"));
        if (repoWorld != null && !repoWorld.isBlank()) {
            if (!VALID_REPO_WORLD.matcher(repoWorld).matches() || repoWorld.contains("..")) {
                logWarn(logger, "Unsafe repo_world '" + repoWorld + "' in " + mapYml);
                return null;
            }
            if (serverRoot == null) {
                logWarn(logger, "Cannot resolve repo_world '" + repoWorld + "' without serverRoot for " + mapYml);
                return null;
            }
            Path resolved = serverRoot.resolve(repoWorld).normalize();
            if (!resolved.startsWith(serverRoot)) {
                logWarn(logger, "Path traversal detected in repo_world '" + repoWorld + "' in " + mapYml);
                return null;
            }
            templateDir = resolved;
        }

        if (!Files.isDirectory(templateDir)
                || !Files.isRegularFile(templateDir.resolve("level.dat"))
                || !Files.isDirectory(templateDir.resolve("region"))) {
            logWarn(logger, "Template world missing level.dat or region/ at " + templateDir + " for map '" + id + "'");
            return null;
        }

        List<ImportedSgWorld.PadSpec> pads = new ArrayList<>();
        // spawn_mode: drop (e.g. pixar) = the pads are spawn spots on the map's own dropper platform: no team concrete
        boolean padBlocks = !"drop".equals(asString(map.get("spawn_mode")));
        if (map.get("pads") instanceof List<?> padList) {
            for (Object o : padList) {
                if (!(o instanceof Map<?, ?> pm) || !(pm.get("center") instanceof List<?> c) || c.size() < 3) continue;
                Integer px = asInt(c.get(0)), py = asInt(c.get(1)), pz = asInt(c.get(2));
                if (px == null || py == null || pz == null) continue;
                Integer half = asInt(pm.get("half"));
                Object yawObj = pm.get("yaw");
                float yaw = yawObj instanceof Number n ? n.floatValue() : 0f;
                pads.add(new ImportedSgWorld.PadSpec(px, py, pz, half != null ? half : 2, yaw, padBlocks));
            }
        }
        List<ImportedSgWorld.ChestSpec> chests = new ArrayList<>();
        if (map.get("chests") instanceof List<?> chestList) {
            for (Object o : chestList) {
                if (!(o instanceof Map<?, ?> cm) || !(cm.get("pos") instanceof List<?> c) || c.size() < 3) continue;
                Integer x = asInt(c.get(0)), y = asInt(c.get(1)), z = asInt(c.get(2));
                if (x == null || y == null || z == null) continue;
                String t = asString(cm.get("tier"));
                LootTable.Tier tier = "centre".equals(t) ? LootTable.Tier.CORNUCOPIA
                        : ("good".equals(t) || "rich".equals(t)) ? LootTable.Tier.GOOD : LootTable.Tier.OUTER;
                chests.add(new ImportedSgWorld.ChestSpec(x, y, z, tier));
            }
        }
        List<int[]> crateSites = new ArrayList<>();
        if (map.get("crate_sites") instanceof List<?> siteList) {
            for (Object o : siteList) {
                if (!(o instanceof List<?> c) || c.size() < 3) continue;
                Integer x = asInt(c.get(0)), y = asInt(c.get(1)), z = asInt(c.get(2));
                if (x != null && y != null && z != null) crateSites.add(new int[]{x, y, z});
            }
        }
        List<ImportedSgWorld.CartSpec> carts = new ArrayList<>();
        if (map.get("carts") instanceof List<?> cartList) {
            for (Object o : cartList) {
                if (!(o instanceof Map<?, ?> cm) || !(cm.get("pos") instanceof List<?> c) || c.size() < 3) continue;
                Integer x = asInt(c.get(0)), y = asInt(c.get(1)), z = asInt(c.get(2));
                if (x == null || y == null || z == null) continue;
                double px = 0, pz = 0;
                if (cm.get("push") instanceof List<?> pl && pl.size() >= 2 && pl.get(0) instanceof Number a && pl.get(1) instanceof Number b) {
                    px = a.doubleValue();
                    pz = b.doubleValue();
                }
                carts.add(new ImportedSgWorld.CartSpec(x, y, z, px, pz));
            }
        }
        // border_schedule: [[wait_seconds, shrink_seconds, size_across], ...] run before the global stages
        List<int[]> schedule = new ArrayList<>();
        if (map.get("border_schedule") instanceof List<?> schedList) {
            for (Object o : schedList) {
                if (!(o instanceof List<?> t) || t.size() < 3) continue;
                Integer wt = asInt(t.get(0)), sh = asInt(t.get(1)), size = asInt(t.get(2));
                if (wt != null && sh != null && size != null && size >= 16) schedule.add(new int[]{Math.max(0, wt), Math.max(1, sh), size});
            }
        }
        // anvils / enchanting_tables (owner 2026-12-07): [{ pos: [x, y, z], facing: north }], placed at round start
        List<ImportedSgWorld.BlockSpec> anvils = parseBlockSpecs(map.get("anvils"));
        List<ImportedSgWorld.BlockSpec> tables = parseBlockSpecs(map.get("enchanting_tables"));
        List<ImportedSgWorld.BlockSpec> crafting = parseBlockSpecs(map.get("crafting_tables"));   // owner 2026-12-15
        // extra_seconds (owner 2026-12-14): the whole round of this map is longer by this much: the first border wait and
        // the round timer both grow, so the shrink, Last Stand, height limit and timer end all move back together
        Integer extraObj = asInt(map.get("extra_seconds"));
        int extra = extraObj == null ? 0 : Math.max(0, Math.min(600, extraObj));
        return new ImportedSgWorld(id, name, cx, cy, cz, radius, boat, minY, maxY, templateDir,
                List.copyOf(pads), List.copyOf(chests), List.copyOf(crateSites), List.copyOf(carts), List.copyOf(schedule),
                List.copyOf(anvils), List.copyOf(tables), List.copyOf(crafting), extra);
    }

    private static List<ImportedSgWorld.BlockSpec> parseBlockSpecs(Object raw) {
        List<ImportedSgWorld.BlockSpec> out = new ArrayList<>();
        if (!(raw instanceof List<?> list)) return out;
        for (Object o : list) {
            if (!(o instanceof Map<?, ?> m) || !(m.get("pos") instanceof List<?> c) || c.size() < 3) continue;
            Integer x = asInt(c.get(0)), y = asInt(c.get(1)), z = asInt(c.get(2));
            if (x == null || y == null || z == null) continue;
            String f = asString(m.get("facing"));
            out.add(new ImportedSgWorld.BlockSpec(x, y, z, f == null || f.isBlank() ? "north" : f.toLowerCase(java.util.Locale.ROOT)));
        }
        return out;
    }

    private static File inferServerRoot(File worldsDir) {
        if (worldsDir == null) return new File(".");
        Path p = worldsDir.toPath().toAbsolutePath().normalize();
        // Expecting <root>/plugins/McmSurvivalGames/worlds
        Path parent1 = p.getParent();
        Path parent2 = parent1 != null ? parent1.getParent() : null;
        Path parent3 = parent2 != null ? parent2.getParent() : null;
        return parent3 != null ? parent3.toFile() : new File(".");
    }

    private static String asString(Object o) {
        return o instanceof String s ? s.trim() : null;
    }

    private static Integer asInt(Object o) {
        return o instanceof Number n ? n.intValue() : null;
    }

    private static void logWarn(Logger logger, String msg) {
        if (logger != null) {
            logger.warning(msg);
        }
    }
}
