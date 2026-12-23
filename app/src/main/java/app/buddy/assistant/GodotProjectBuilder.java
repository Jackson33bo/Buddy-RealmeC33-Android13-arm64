package app.buddy.assistant;

import java.io.File;
import java.io.FileOutputStream;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

/**
 * Creates complete Godot 4 project skeletons without Linux/Termux.
 * Uses text resources (.gd/.tscn/.tres/project.godot) so it works in Android-only environments.
 */
final class GodotProjectBuilder {
    static final class Result {
        final boolean ok;
        final File root;
        final int filesCreated;
        final List<String> warnings = new ArrayList<>();
        final List<String> mainFiles = new ArrayList<>();
        Result(boolean ok, File root, int filesCreated) { this.ok = ok; this.root = root; this.filesCreated = filesCreated; }
    }

    private GodotProjectBuilder() {}

    static Result create(File root, String name, String template, String description, boolean overwrite) throws Exception {
        if (root == null) throw new IllegalArgumentException("Ruta inválida");
        if (!root.exists() && !root.mkdirs()) throw new IllegalArgumentException("No se pudo crear la carpeta: " + root);
        String t = (template == null || template.trim().isEmpty()) ? "platformer_2d" : template.trim().toLowerCase();
        String gameName = (name == null || name.trim().isEmpty()) ? "Buddy Godot Game" : name.trim();
        String desc = description == null ? "" : description.trim();
        int count = 0;

        // Common dirs
        List<String> dirs = Arrays.asList(
                "scenes", "scripts", "assets", "assets/sprites", "assets/audio", "assets/ui", "levels"
        );
        for (String d : dirs) {
            File f = new File(root, d);
            if (!f.exists()) f.mkdirs();
        }

        // project.godot
        count += write(root, "project.godot", projectGodot(gameName, t), overwrite);
        count += write(root, "README.txt", readme(gameName, t, desc), overwrite);
        count += write(root, "icon.svg", iconSvg(), overwrite);

        if ("topdown_2d".equals(t)) {
            count += write(root, "scripts/player.gd", topdownPlayerGd(), overwrite);
            count += write(root, "scripts/enemy.gd", topdownEnemyGd(), overwrite);
            count += write(root, "scripts/main.gd", topdownMainGd(), overwrite);
            count += write(root, "scenes/main.tscn", topdownMainTscn(), overwrite);
            count += write(root, "scenes/player.tscn", topdownPlayerTscn(), overwrite);
            count += write(root, "scenes/enemy.tscn", topdownEnemyTscn(), overwrite);
        } else {
            // default: platformer_2d (also used for empty_2d base)
            count += write(root, "scripts/player.gd", platformerPlayerGd(), overwrite);
            count += write(root, "scripts/enemy.gd", platformerEnemyGd(), overwrite);
            count += write(root, "scripts/coin.gd", coinGd(), overwrite);
            count += write(root, "scripts/hud.gd", hudGd(), overwrite);
            count += write(root, "scripts/main.gd", platformerMainGd(), overwrite);
            count += write(root, "scripts/game_manager.gd", gameManagerGd(), overwrite);
            count += write(root, "scenes/main.tscn", platformerMainTscn(gameName), overwrite);
            count += write(root, "scenes/player.tscn", playerTscn(), overwrite);
            count += write(root, "scenes/enemy.tscn", enemyTscn(), overwrite);
            count += write(root, "scenes/coin.tscn", coinTscn(), overwrite);
            count += write(root, "scenes/hud.tscn", hudTscn(), overwrite);
            count += write(root, "scenes/level_01.tscn", levelTscn(), overwrite);
        }

        Result r = new Result(true, root, count);
        r.mainFiles.add("project.godot");
        r.mainFiles.add("scenes/main.tscn");
        r.mainFiles.add("scripts/player.gd");
        r.mainFiles.add("scripts/main.gd");
        if (!"topdown_2d".equals(t)) {
            r.mainFiles.add("scenes/level_01.tscn");
            r.mainFiles.add("scenes/enemy.tscn");
            r.mainFiles.add("scenes/coin.tscn");
        }
        if (desc.isEmpty()) r.warnings.add("No se recibió descripción detallada; se generó una base jugable genérica que puedes ampliar.");
        r.warnings.add("Los visuales usan formas/bloques integrados para no depender de assets externos. Puedes reemplazarlos por sprites en assets/.");
        r.warnings.add("La ejecución requiere Godot 4.x instalado; la creación del proyecto no requirió Linux.");
        return r;
    }

    private static int write(File root, String rel, String content, boolean overwrite) throws Exception {
        File f = new File(root, rel);
        File p = f.getParentFile();
        if (p != null && !p.exists()) p.mkdirs();
        if (f.exists() && !overwrite) return 0;
        FileOutputStream out = new FileOutputStream(f, false);
        try { out.write(content.getBytes(StandardCharsets.UTF_8)); } finally { try { out.close(); } catch (Exception ignored) {} }
        return 1;
    }

    private static String projectGodot(String name, String template) {
        return "; Engine configuration file.\n"
                + "config_version=5\n\n"
                + "[application]\n"
                + "config/name=\"" + esc(name) + "\"\n"
                + "run/main_scene=\"res://scenes/main.tscn\"\n"
                + "config/features=PackedStringArray(\"4.2\", \"GL Compatibility\")\n"
                + "config/icon=\"res://icon.svg\"\n\n"
                + "[display]\n"
                + "window/size/viewport_width=1280\n"
                + "window/size/viewport_height=720\n"
                + "window/stretch/mode=\"canvas_items\"\n\n"
                + "[input]\n"
                + "move_left={\"deadzone\":0.5,\"events\":[Object(InputEventKey,\"physical_keycode\":65),Object(InputEventKey,\"physical_keycode\":4194319)]}\n"
                + "move_right={\"deadzone\":0.5,\"events\":[Object(InputEventKey,\"physical_keycode\":68),Object(InputEventKey,\"physical_keycode\":4194321)]}\n"
                + "jump={\"deadzone\":0.5,\"events\":[Object(InputEventKey,\"physical_keycode\":32),Object(InputEventKey,\"physical_keycode\":87),Object(InputEventKey,\"physical_keycode\":4194320)]}\n\n"
                + "[rendering]\n"
                + "renderer/rendering_method=\"gl_compatibility\"\n";
    }

    private static String readme(String name, String template, String desc) {
        return "Proyecto: " + name + "\n"
                + "Plantilla: " + template + "\n"
                + "Generado por: Buddy (sin dependencia de Linux)\n\n"
                + "Idea:\n" + (desc.isEmpty() ? "(sin descripción)" : desc) + "\n\n"
                + "Cómo abrir:\n1. Instala Godot 4.x.\n2. Abre Godot y selecciona Import/Scan en esta carpeta.\n3. Ejecuta la escena principal scenes/main.tscn.\n\n"
                + "Contenido:\n- project.godot\n- scenes/: escenas\n- scripts/: lógica GDScript\n- assets/: recursos (sprites/sonidos/ui)\n";
    }

    private static String iconSvg() {
        return "<svg xmlns='http://www.w3.org/2000/svg' width='128' height='128'>"
                + "<defs><linearGradient id='g' x1='0' y1='0' x2='1' y2='1'>"
                + "<stop offset='0%' stop-color='#7C4DFF'/><stop offset='100%' stop-color='#00B0FF'/>"
                + "</linearGradient></defs>"
                + "<rect rx='28' ry='28' width='128' height='128' fill='url(#g)'/>"
                + "<circle cx='44' cy='52' r='8' fill='white'/><circle cx='84' cy='52' r='8' fill='white'/>"
                + "<rect x='36' y='78' width='56' height='10' rx='5' fill='white'/></svg>\n";
    }

    private static String platformerPlayerGd() {
        return "extends CharacterBody2D\n\n"
                + "@export var speed := 280.0\n"
                + "@export var jump_velocity := -430.0\n"
                + "var gravity: float = ProjectSettings.get_setting(\"physics/2d/default_gravity\")\n"
                + "var score := 0\n\n"
                + "func _physics_process(delta: float) -> void:\n"
                + "\tif not is_on_floor():\n\t\tvelocity.y += gravity * delta\n"
                + "\tif Input.is_action_just_pressed(\"jump\") and is_on_floor():\n\t\tvelocity.y = jump_velocity\n"
                + "\tvar direction := Input.get_axis(\"move_left\", \"move_right\")\n"
                + "\tif direction:\n\t\tvelocity.x = direction * speed\n\telse:\n\t\tvelocity.x = move_toward(velocity.x, 0, speed)\n"
                + "\tmove_and_slide()\n\n"
                + "func add_score(v: int) -> void:\n\tscore += v\n\tvar hud = get_tree().current_scene.find_child(\"HUD\", true, false)\n\tif hud and hud.has_method(\"set_score\"):\n\t\thud.set_score(score)\n";
    }

    private static String platformerEnemyGd() {
        return "extends CharacterBody2D\n\n"
                + "@export var speed := 60.0\n"
                + "@export var direction := -1\n"
                + "var gravity: float = ProjectSettings.get_setting(\"physics/2d/default_gravity\")\n\n"
                + "func _physics_process(delta: float) -> void:\n"
                + "\tif not is_on_floor():\n\t\tvelocity.y += gravity * delta\n"
                + "\tvelocity.x = direction * speed\n"
                + "\tmove_and_slide()\n"
                + "\tif is_on_wall():\n\t\tdirection *= -1\n\n"
                + "func _on_hitbox_body_entered(body: Node) -> void:\n"
                + "\tif body.name == \"Player\":\n\t\tbody.global_position = Vector2(120, 300)\n\t\tbody.velocity = Vector2.ZERO\n";
    }

    private static String coinGd() {
        return "extends Area2D\n\n"
                + "@export var value := 1\n\n"
                + "func _ready() -> void:\n\tbody_entered.connect(_on_body_entered)\n\n"
                + "func _on_body_entered(body: Node) -> void:\n"
                + "\tif body.name == \"Player\":\n\t\tif body.has_method(\"add_score\"):\n\t\t\tbody.add_score(value)\n\t\tqueue_free()\n";
    }

    private static String hudGd() {
        return "extends CanvasLayer\n\n"
                + "@onready var score_label: Label = $ScoreLabel\n\n"
                + "func _ready() -> void:\n\tset_score(0)\n\n"
                + "func set_score(v: int) -> void:\n\tif score_label:\n\t\tscore_label.text = \"Puntos: %d\" % v\n";
    }

    private static String gameManagerGd() {
        return "extends Node\n\n"
                + "func _ready() -> void:\n\tprint(\"Buddy Godot project listo\")\n";
    }

    private static String platformerMainGd() {
        return "extends Node2D\n\n"
                + "func _ready() -> void:\n\tprint(\"Main scene loaded\")\n\n"
                + "func _unhandled_input(event: InputEvent) -> void:\n"
                + "\tif event.is_action_pressed(\"ui_cancel\"):\n\t\tget_tree().quit()\n";
    }

    private static String topdownPlayerGd() {
        return "extends CharacterBody2D\n\n@export var speed := 260.0\n\nfunc _physics_process(_delta: float) -> void:\n\tvar dir := Input.get_vector(\"move_left\", \"move_right\", \"jump\", \"ui_down\")\n\t# jump is used as up in this simple template\n\tvelocity = dir * speed\n\tmove_and_slide()\n";
    }

    private static String topdownEnemyGd() {
        return "extends CharacterBody2D\n\n@export var speed := 70.0\nvar dir := Vector2.LEFT\n\nfunc _physics_process(_delta: float) -> void:\n\tvelocity = dir * speed\n\tmove_and_slide()\n\tif is_on_wall():\n\t\tdir = -dir\n";
    }

    private static String topdownMainGd() {
        return "extends Node2D\n\nfunc _ready() -> void:\n\tprint(\"Topdown template listo\")\n";
    }

    private static String platformerMainTscn(String name) {
        return "[gd_scene load_steps=3 format=3]\n\n"
                + "[ext_resource type=\"PackedScene\" path=\"res://scenes/level_01.tscn\" id=\"1\"]\n"
                + "[ext_resource type=\"PackedScene\" path=\"res://scenes/hud.tscn\" id=\"2\"]\n"
                + "[ext_resource type=\"Script\" path=\"res://scripts/main.gd\" id=\"3\"]\n\n"
                + "[node name=\"Main\" type=\"Node2D\"]\n"
                + "script = ExtResource(\"3\")\n\n"
                + "[node name=\"Level01\" parent=\".\" instance=ExtResource(\"1\")]\n\n"
                + "[node name=\"HUD\" parent=\".\" instance=ExtResource(\"2\")]\n";
    }

    private static String playerTscn() {
        return "[gd_scene load_steps=3 format=3]\n\n"
                + "[ext_resource type=\"Script\" path=\"res://scripts/player.gd\" id=\"1\"]\n\n"
                + "[sub_resource type=\"RectangleShape2D\" id=\"RectangleShape2D_1\"]\nsize = Vector2(28, 40)\n\n"
                + "[node name=\"Player\" type=\"CharacterBody2D\"]\nscript = ExtResource(\"1\")\n\n"
                + "[node name=\"CollisionShape2D\" type=\"CollisionShape2D\" parent=\".\"]\nshape = SubResource(\"RectangleShape2D_1\")\n\n"
                + "[node name=\"Body\" type=\"ColorRect\" parent=\".\"]\noffset_left = -14.0\noffset_top = -20.0\noffset_right = 14.0\noffset_bottom = 20.0\ncolor = Color(0.2, 0.8, 1, 1)\n\n"
                + "[node name=\"Camera2D\" type=\"Camera2D\" parent=\".\"]\nposition_smoothing_enabled = true\n";
    }

    private static String enemyTscn() {
        return "[gd_scene load_steps=3 format=3]\n\n"
                + "[ext_resource type=\"Script\" path=\"res://scripts/enemy.gd\" id=\"1\"]\n\n"
                + "[sub_resource type=\"RectangleShape2D\" id=\"RectangleShape2D_1\"]\nsize = Vector2(30, 24)\n\n"
                + "[node name=\"Enemy\" type=\"CharacterBody2D\"]\nscript = ExtResource(\"1\")\n\n"
                + "[node name=\"CollisionShape2D\" type=\"CollisionShape2D\" parent=\".\"]\nshape = SubResource(\"RectangleShape2D_1\")\n\n"
                + "[node name=\"Body\" type=\"ColorRect\" parent=\".\"]\noffset_left = -15.0\noffset_top = -12.0\noffset_right = 15.0\noffset_bottom = 12.0\ncolor = Color(1, 0.3, 0.3, 1)\n\n"
                + "[node name=\"Hitbox\" type=\"Area2D\" parent=\".\"]\n\n"
                + "[node name=\"HitShape\" type=\"CollisionShape2D\" parent=\"Hitbox\"]\nshape = SubResource(\"RectangleShape2D_1\")\n\n"
                + "[connection signal=\"body_entered\" from=\"Hitbox\" to=\".\" method=\"_on_hitbox_body_entered\"]\n";
    }

    private static String coinTscn() {
        return "[gd_scene load_steps=3 format=3]\n\n"
                + "[ext_resource type=\"Script\" path=\"res://scripts/coin.gd\" id=\"1\"]\n\n"
                + "[sub_resource type=\"CircleShape2D\" id=\"CircleShape2D_1\"]\nradius = 10.0\n\n"
                + "[node name=\"Coin\" type=\"Area2D\"]\nscript = ExtResource(\"1\")\n\n"
                + "[node name=\"CollisionShape2D\" type=\"CollisionShape2D\" parent=\".\"]\nshape = SubResource(\"CircleShape2D_1\")\n\n"
                + "[node name=\"Visual\" type=\"ColorRect\" parent=\".\"]\noffset_left = -8.0\noffset_top = -8.0\noffset_right = 8.0\noffset_bottom = 8.0\ncolor = Color(1, 0.85, 0.2, 1)\n";
    }

    private static String hudTscn() {
        return "[gd_scene load_steps=2 format=3]\n\n"
                + "[ext_resource type=\"Script\" path=\"res://scripts/hud.gd\" id=\"1\"]\n\n"
                + "[node name=\"HUD\" type=\"CanvasLayer\"]\nscript = ExtResource(\"1\")\n\n"
                + "[node name=\"ScoreLabel\" type=\"Label\" parent=\".\"]\noffset_left = 24.0\noffset_top = 20.0\noffset_right = 260.0\noffset_bottom = 60.0\ntext = \"Puntos: 0\"\n";
    }

    private static String levelTscn() {
        return "[gd_scene load_steps=6 format=3]\n\n"
                + "[ext_resource type=\"PackedScene\" path=\"res://scenes/player.tscn\" id=\"1\"]\n"
                + "[ext_resource type=\"PackedScene\" path=\"res://scenes/enemy.tscn\" id=\"2\"]\n"
                + "[ext_resource type=\"PackedScene\" path=\"res://scenes/coin.tscn\" id=\"3\"]\n\n"
                + "[sub_resource type=\"RectangleShape2D\" id=\"RectangleShape2D_floor\"]\nsize = Vector2(1200, 40)\n\n"
                + "[sub_resource type=\"RectangleShape2D\" id=\"RectangleShape2D_plat\"]\nsize = Vector2(220, 24)\n\n"
                + "[node name=\"Level01\" type=\"Node2D\"]\n\n"
                + "[node name=\"Background\" type=\"ColorRect\" parent=\".\"]\noffset_right = 1280.0\noffset_bottom = 720.0\ncolor = Color(0.12, 0.16, 0.24, 1)\n\n"
                + "[node name=\"Floor\" type=\"StaticBody2D\" parent=\".\"]\nposition = Vector2(640, 660)\n\n"
                + "[node name=\"CollisionShape2D\" type=\"CollisionShape2D\" parent=\"Floor\"]\nshape = SubResource(\"RectangleShape2D_floor\")\n\n"
                + "[node name=\"Visual\" type=\"ColorRect\" parent=\"Floor\"]\noffset_left = -600.0\noffset_top = -20.0\noffset_right = 600.0\noffset_bottom = 20.0\ncolor = Color(0.3, 0.55, 0.3, 1)\n\n"
                + "[node name=\"Platform1\" type=\"StaticBody2D\" parent=\".\"]\nposition = Vector2(420, 520)\n\n"
                + "[node name=\"CollisionShape2D\" type=\"CollisionShape2D\" parent=\"Platform1\"]\nshape = SubResource(\"RectangleShape2D_plat\")\n\n"
                + "[node name=\"Visual\" type=\"ColorRect\" parent=\"Platform1\"]\noffset_left = -110.0\noffset_top = -12.0\noffset_right = 110.0\noffset_bottom = 12.0\ncolor = Color(0.45, 0.35, 0.25, 1)\n\n"
                + "[node name=\"Platform2\" type=\"StaticBody2D\" parent=\".\"]\nposition = Vector2(820, 420)\n\n"
                + "[node name=\"CollisionShape2D\" type=\"CollisionShape2D\" parent=\"Platform2\"]\nshape = SubResource(\"RectangleShape2D_plat\")\n\n"
                + "[node name=\"Visual\" type=\"ColorRect\" parent=\"Platform2\"]\noffset_left = -110.0\noffset_top = -12.0\noffset_right = 110.0\noffset_bottom = 12.0\ncolor = Color(0.45, 0.35, 0.25, 1)\n\n"
                + "[node name=\"Player\" parent=\".\" instance=ExtResource(\"1\")]\nposition = Vector2(120, 560)\n\n"
                + "[node name=\"Enemy\" parent=\".\" instance=ExtResource(\"2\")]\nposition = Vector2(820, 560)\n\n"
                + "[node name=\"Coin1\" parent=\".\" instance=ExtResource(\"3\")]\nposition = Vector2(420, 470)\n\n"
                + "[node name=\"Coin2\" parent=\".\" instance=ExtResource(\"3\")]\nposition = Vector2(820, 370)\n\n"
                + "[node name=\"Coin3\" parent=\".\" instance=ExtResource(\"3\")]\nposition = Vector2(1040, 560)\n\n"
                + "[node name=\"Info\" type=\"Label\" parent=\".\"]\noffset_left = 24.0\noffset_top = 52.0\noffset_right = 640.0\noffset_bottom = 90.0\ntext = \"A/D o flechas: mover | Espacio/W: saltar | Esc: salir\"\n";
    }

    private static String topdownMainTscn() {
        return "[gd_scene load_steps=4 format=3]\n\n"
                + "[ext_resource type=\"Script\" path=\"res://scripts/main.gd\" id=\"1\"]\n"
                + "[ext_resource type=\"PackedScene\" path=\"res://scenes/player.tscn\" id=\"2\"]\n"
                + "[ext_resource type=\"PackedScene\" path=\"res://scenes/enemy.tscn\" id=\"3\"]\n\n"
                + "[node name=\"Main\" type=\"Node2D\"]\nscript = ExtResource(\"1\")\n\n"
                + "[node name=\"Player\" parent=\".\" instance=ExtResource(\"2\")]\nposition = Vector2(200, 300)\n\n"
                + "[node name=\"Enemy\" parent=\".\" instance=ExtResource(\"3\")]\nposition = Vector2(700, 300)\n";
    }

    private static String topdownPlayerTscn() {
        return "[gd_scene load_steps=3 format=3]\n\n[ext_resource type=\"Script\" path=\"res://scripts/player.gd\" id=\"1\"]\n\n[sub_resource type=\"RectangleShape2D\" id=\"RectangleShape2D_1\"]\nsize = Vector2(28, 28)\n\n[node name=\"Player\" type=\"CharacterBody2D\"]\nscript = ExtResource(\"1\")\n\n[node name=\"CollisionShape2D\" type=\"CollisionShape2D\" parent=\".\"]\nshape = SubResource(\"RectangleShape2D_1\")\n\n[node name=\"Body\" type=\"ColorRect\" parent=\".\"]\noffset_left = -14.0\noffset_top = -14.0\noffset_right = 14.0\noffset_bottom = 14.0\ncolor = Color(0.2, 0.8, 1, 1)\n";
    }

    private static String topdownEnemyTscn() {
        return "[gd_scene load_steps=3 format=3]\n\n[ext_resource type=\"Script\" path=\"res://scripts/enemy.gd\" id=\"1\"]\n\n[sub_resource type=\"RectangleShape2D\" id=\"RectangleShape2D_1\"]\nsize = Vector2(28, 28)\n\n[node name=\"Enemy\" type=\"CharacterBody2D\"]\nscript = ExtResource(\"1\")\n\n[node name=\"CollisionShape2D\" type=\"CollisionShape2D\" parent=\".\"]\nshape = SubResource(\"RectangleShape2D_1\")\n\n[node name=\"Body\" type=\"ColorRect\" parent=\".\"]\noffset_left = -14.0\noffset_top = -14.0\noffset_right = 14.0\noffset_bottom = 14.0\ncolor = Color(1, 0.35, 0.35, 1)\n";
    }

    private static String esc(String s) {
        return s == null ? "" : s.replace("\\", "\\\\").replace("\"", "\\\"");
    }
}
