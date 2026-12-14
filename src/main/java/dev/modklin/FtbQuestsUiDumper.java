package dev.modklin;

import com.google.gson.GsonBuilder;
import com.mojang.logging.LogUtils;
import java.io.*;
import java.nio.file.*;
import java.nio.file.attribute.BasicFileAttributes;
import java.util.*;
import java.util.regex.Pattern;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.packs.resources.Resource;
import net.minecraft.server.packs.resources.ResourceManager;
import org.slf4j.Logger;

final class FtbQuestsUiDumper {
    private static final Logger LOG = LogUtils.getLogger();
    private static final String ASSETS = "ftbquests_assets";
    private static final String SHAPES = "textures/shapes/";
    private static final Pattern TEXTURE = Pattern.compile("(?<![a-z0-9_.-])[a-z0-9_.-]+:textures/[a-z0-9_./-]+\\.png");
    private static final ResourceLocation THEME = ResourceLocation.fromNamespaceAndPath("ftbquests", "ftb_quests_theme.txt");

    private final Path stage;
    private final ResourceManager manager;
    private final List<String> sources = new ArrayList<>();
    private final Map<String,String> defaults = new TreeMap<>();
    private final Map<String,Map<String,String>> sections = new TreeMap<>();
    private final Map<String,Map<String,String>> shapes = new TreeMap<>();
    private final Map<String,String> gui = new TreeMap<>(), referenced = new TreeMap<>();
    private final Set<String> references = new TreeSet<>();
    private final List<String> missing = new ArrayList<>();
    private int textures;

    private FtbQuestsUiDumper(Path stage, ResourceManager manager) {
        this.stage = stage;
        this.manager = manager;
    }

    static void clearAssets(Path root) throws IOException {
        Path assets = root.resolve(ASSETS);
        if (Files.exists(assets, LinkOption.NOFOLLOW_LINKS)) Dump.deletePrevious(assets);
    }

    static String export(Path stage, Path quests, ResourceManager manager, boolean present) throws IOException {
        clearAssets(stage);
        var file = stage.resolve("ftbquests_ui.json");
        if (!present) {
            Files.writeString(file, "{\"ftb_quests_present\":false}\n");
            return "FTB Quests отсутствует";
        }
        var ui = new FtbQuestsUiDumper(stage, manager);
        ui.theme();
        ui.list("ftbquests", "textures/shapes");
        ui.list("ftbquests", "textures/gui");
        ui.list("ftbquests", "textures/tasks");
        ui.list("ftblibrary", "textures/icons");
        ui.defaults.values().forEach(ui::scan);
        ui.sections.values().forEach(section -> section.values().forEach(ui::scan));
        ui.scanQuests(quests);
        ui.resolve();
        try (var writer = Files.newBufferedWriter(file)) {
            new GsonBuilder().setPrettyPrinting().disableHtmlEscaping().create().toJson(Map.of(
                "ftb_quests_present", true, "theme_sources", ui.sources, "theme_defaults", ui.defaults,
                "theme_sections", ui.sections, "shapes", ui.shapes, "gui_textures", ui.gui,
                "referenced_textures", ui.referenced, "missing_textures", ui.missing), writer);
        }
        return "FTB Quests — форм " + ui.shapes.size() + ", текстур " + ui.textures;
    }

    private void theme() {
        try {
            for (Resource resource : manager.getResourceStack(THEME)) {
                try (var reader = resource.openAsReader()) {
                    String source = resource.sourcePackId();
                    var lines = reader.lines().toList();
                    sources.add(source);
                    var current = defaults;
                    for (String line : lines) {
                        line = line.strip();
                        if (line.isEmpty() || line.startsWith("#") || line.startsWith("//")) continue;
                        if (line.startsWith("[") && line.endsWith("]")) {
                            String selector = line.substring(1, line.length() - 1).strip();
                            current = selector.equals("*") ? defaults :
                                sections.computeIfAbsent(selector, key -> new TreeMap<>());
                        } else {
                            int colon = line.indexOf(':');
                            if (colon > 0) current.put(line.substring(0, colon).strip(), line.substring(colon + 1).strip());
                        }
                    }
                } catch (Exception e) {
                    LOG.warn("Cannot read {} from {}", THEME, resource, e);
                }
            }
        } catch (Exception e) {
            LOG.warn("Cannot list {}", THEME, e);
        }
    }

    private void list(String namespace, String folder) {
        try {
            manager.listResources(folder, id -> namespace.equals(id.getNamespace()) && id.getPath().endsWith(".png"))
                .forEach((id, resource) -> {
                    try {
                        String path = id.getPath();
                        if (path.startsWith(SHAPES)) {
                            String name = path.substring(SHAPES.length());
                            String target = copy(resource, "shapes/" + name);
                            int slash = name.lastIndexOf('/');
                            String layer = name.substring(slash + 1, name.length() - 4);
                            if (slash > 0 && Set.of("background", "outline", "shape").contains(layer))
                                shapes.computeIfAbsent(name.substring(0, slash), key -> new TreeMap<>()).put(layer, target);
                        } else {
                            gui.put(id.toString(), copy(resource, "gui/" + namespace + "/" + path.substring("textures/".length())));
                        }
                    } catch (Exception e) {
                        LOG.warn("Cannot export {}", id, e);
                    }
                });
        } catch (Exception e) {
            LOG.warn("Cannot list {}:{}", namespace, folder, e);
        }
    }

    private static void validate(String relative) throws IOException {
        for (String part : relative.split("/", -1)) {
            if (part.isEmpty() || part.equals(".") || part.equals("..") || part.contains("\\") || part.contains(":"))
                throw new IOException("Invalid asset path " + relative);
        }
    }

    private String copy(Resource resource, String relative) throws IOException {
        validate(relative);
        Path target = stage.resolve(ASSETS).resolve(relative);
        Files.createDirectories(target.getParent());
        boolean created = false;
        try (var in = resource.open(); var out = Files.newOutputStream(target, StandardOpenOption.CREATE_NEW)) {
            created = true;
            in.transferTo(out);
        } catch (IOException | RuntimeException e) {
            if (created) Files.deleteIfExists(target);
            throw e;
        }
        textures++;
        return ASSETS + "/" + relative;
    }

    private void scan(String line) {
        var matcher = TEXTURE.matcher(line);
        while (matcher.find()) references.add(matcher.group());
    }

    private void scanQuests(Path quests) {
        if (!Files.isDirectory(quests, LinkOption.NOFOLLOW_LINKS)) return;
        try {
            Files.walkFileTree(quests, new SimpleFileVisitor<>() {
                @Override
                public FileVisitResult visitFile(Path file, BasicFileAttributes attrs) {
                    if (attrs.isRegularFile() && file.toString().endsWith(".snbt")) {
                        try (var lines = Files.lines(file)) {
                            lines.forEach(FtbQuestsUiDumper.this::scan);
                        } catch (Exception e) {
                            LOG.warn("Cannot read {}", file, e);
                        }
                    }
                    return FileVisitResult.CONTINUE;
                }

                @Override
                public FileVisitResult visitFileFailed(Path file, IOException error) {
                    LOG.warn("Cannot access {}", file, error);
                    return FileVisitResult.CONTINUE;
                }
            });
        } catch (Exception e) {
            LOG.warn("Cannot scan {}", quests, e);
        }
    }

    private void resolve() {
        for (String key : references) {
            try {
                var id = ResourceLocation.parse(key);
                validate(id.getNamespace() + "/" + id.getPath());
                var resource = manager.getResource(id);
                if (resource.isPresent()) {
                    referenced.put(key, copy(resource.get(), "referenced/" + id.getNamespace() + "/" + id.getPath()));
                    continue;
                }
            } catch (Exception e) {
                LOG.warn("Cannot export {}", key, e);
            }
            missing.add(key);
        }
    }
}
