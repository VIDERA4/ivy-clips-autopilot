"""Render reusable low-poly 3D environments for 2D-over-3D Shorts."""
import argparse
import math
import sys
from pathlib import Path
import bpy
from mathutils import Vector

PALETTES = {
    "city": ["#18263e", "#344d6a", "#c5a46b"],
    "office": ["#23394b", "#60788a", "#9db3bd"],
    "studio": ["#29203f", "#655487", "#e2bd7c"],
    "home": ["#394b50", "#8a7965", "#c5b08b"],
    "street": ["#26394b", "#6c7880", "#d0b17c"],
    "warehouse": ["#303b43", "#727b7e", "#b58c5d"]
}

def hex_rgb(value):
    value = value.lstrip("#")
    return tuple(int(value[i:i+2], 16)/255 for i in (0,2,4))

def material(name, color, metallic=0.0, roughness=0.75):
    mat = bpy.data.materials.new(name)
    mat.diffuse_color = (*hex_rgb(color), 1)
    mat.use_nodes = True
    bsdf = mat.node_tree.nodes.get("Principled BSDF")
    bsdf.inputs["Base Color"].default_value = (*hex_rgb(color), 1)
    bsdf.inputs["Metallic"].default_value = metallic
    bsdf.inputs["Roughness"].default_value = roughness
    return mat

def cube(name, location, scale, mat, bevel=0.0):
    bpy.ops.mesh.primitive_cube_add(size=1, location=location)
    obj = bpy.context.object
    obj.name = name
    obj.dimensions = scale
    bpy.ops.object.transform_apply(location=False, rotation=False, scale=True)
    obj.data.materials.append(mat)
    if bevel:
        mod = obj.modifiers.new("Soft architectural edges", "BEVEL")
        mod.width = bevel
        mod.segments = 2
        obj.modifiers.new("Weighted corner normals", "WEIGHTED_NORMAL")
    return obj

def cylinder(name, location, radius, depth, mat):
    bpy.ops.mesh.primitive_cylinder_add(vertices=32, radius=radius, depth=depth, location=location)
    obj = bpy.context.object
    obj.name = name
    obj.data.materials.append(mat)
    return obj

def sphere(name, location, scale, mat):
    bpy.ops.mesh.primitive_uv_sphere_add(segments=24, ring_count=12, location=location)
    obj = bpy.context.object
    obj.name = name
    obj.scale = scale
    obj.data.materials.append(mat)
    return obj

def setup_scene(kind):
    bpy.ops.object.select_all(action="SELECT")
    bpy.ops.object.delete(use_global=False)
    colors = PALETTES[kind]
    wall = material(kind+"-wall", colors[0])
    trim = material(kind+"-trim", colors[1], 0.15)
    warm = material(kind+"-warm-light", colors[2], 0.05)
    glass = material(kind+"-glass", "#456b82", 0.35, 0.22)
    dark = material(kind+"-dark", "#17212d")
    floor = material(kind+"-floor", "#3a4650")
    green = material(kind+"-plant", "#52765b")
    # Large floor and horizon architecture.
    cube("Ground", (0,0,-0.35), (24,24,0.7), floor, 0.08)
    if kind == "city":
        for i in range(9):
            x = -10 + i*2.5
            height = 4.5 + (i*7 % 6)
            cube("Distant tower", (x,5,height/2-0.2), (2.1,1.5,height), wall if i%2 else trim, 0.05)
            for z in range(1, int(height), 2):
                cube("Lit window", (x,4.22,z), (0.22,0.08,0.48), warm)
        cube("Road", (0,-2,-0.02), (24,10,0.12), dark)
        for x in (-4,0,4):
            cube("Road marking", (x,-4,0.06), (0.12,2,0.03), warm)
    elif kind == "office":
        cube("Back wall", (0,5,4), (20,0.5,8), wall)
        for x in (-6,-2,2,6):
            cube("Window", (x,4.68,4.5), (2.7,0.08,4.5), glass, 0.06)
            cube("Window mullion", (x,4.58,4.5), (0.08,0.12,4.6), trim)
        cube("Desk", (0,0,1.5), (8,2,0.25), trim, 0.08)
        for x in (-3,3):
            cube("Desk leg", (x,0,0.7), (0.18,1.5,1.5), dark)
            cube("Monitor", (x,-0.1,2.6), (1.25,0.12,0.85), dark, 0.04)
            cube("Monitor screen", (x,-0.18,2.62), (1.08,0.02,0.67), glass)
    elif kind == "studio":
        cube("Stage wall", (0,5,4), (20,0.5,8), wall)
        cylinder("Stage platform", (0,0,0.2), 5.0, 0.4, trim)
        bpy.ops.mesh.primitive_torus_add(major_radius=2.3, minor_radius=0.09, major_segments=64, minor_segments=12, location=(0,4.5,4.5), rotation=(math.pi/2,0,0))
        bpy.context.object.data.materials.append(warm)
        for x in (-6,6):
            cylinder("Stage light stand", (x,1,2.7), 0.12, 5.4, dark)
            sphere("Stage light", (x,1,5.5), (0.45,0.45,0.3), warm)
    elif kind == "home":
        cube("Back wall", (0,5,3.5), (20,0.5,7), wall)
        cube("Window", (-5,4.68,4), (3.5,0.08,2.7), glass, 0.05)
        cube("Sofa base", (0,1,0.8), (5,1.4,0.8), trim, 0.15)
        cube("Sofa back", (0,1.6,1.5), (5,0.45,1.1), wall, 0.12)
        cube("Coffee table", (0,-1.4,0.7), (3,1.6,0.18), warm, 0.08)
        for x in (-1.2,1.2):
            cube("Table leg", (x,-1.4,0.35), (0.12,0.12,0.7), dark)
        cylinder("Plant pot", (6,1,0.6), 0.45, 1.0, trim)
        for z in (1.3,1.8,2.1):
            sphere("Plant leaves", (6,1,z), (0.7,0.5,0.65), green)
    elif kind == "street":
        for x in (-7,7):
            cube("Street building", (x,4,4), (5,3,8), wall, 0.08)
            for z in (2,4,6):
                for xx in (-1.2,1.2):
                    cube("Shop window", (x+xx,2.44,z), (0.9,0.08,1.2), glass)
        cube("Street road", (0,0,-0.03), (9,20,0.12), dark)
        for y in range(-7,8,4):
            cube("Road stripe", (0,y,0.05), (0.18,1.6,0.03), warm)
    else:
        cube("Warehouse back wall", (0,7,4), (20,0.5,8), wall)
        for x in range(-8,9,4):
            cube("Steel support", (x,4,4), (0.22,0.22,8), trim)
            cube("Roof beam", (x,4,7.8), (4,0.25,0.25), trim)
        for x in (-5,0,5):
            for y in (1,3):
                cube("Shipping crate", (x,y,0.9), (2,1.8,1.8), warm, 0.08)
    # Camera, world, and soft cinematic lights.
    bpy.ops.object.camera_add(location=(0,-14,8))
    camera = bpy.context.object
    target = Vector((0,1.5,3.1))
    camera.rotation_euler = (target-camera.location).to_track_quat("-Z","Y").to_euler()
    camera.data.lens = 48
    camera.data.dof.use_dof = False
    bpy.context.scene.camera = camera
    world = bpy.context.scene.world
    world.color = (0.12,0.12,0.12)
    world.use_nodes = True
    world.node_tree.nodes["Background"].inputs[0].default_value = (0.16,0.19,0.24,1)
    world.node_tree.nodes["Background"].inputs[1].default_value = 0.55
    bpy.ops.object.light_add(type="AREA", location=(0,-5,11))
    key = bpy.context.object
    key.data.energy = 1800
    key.data.shape = "DISK"
    key.data.size = 9
    key.rotation_euler = (math.radians(25),0,0)
    bpy.ops.object.light_add(type="AREA", location=(-7,2,6))
    rim = bpy.context.object
    rim.data.energy = 1250
    rim.data.shape = "DISK"
    rim.data.size = 6
    rim.rotation_euler = (math.radians(35), 0, math.radians(-35))
    bpy.ops.object.light_add(type="AREA", location=(7,3,7))
    fill = bpy.context.object
    fill.data.energy = 900
    fill.data.size = 7
    fill.rotation_euler = (math.radians(20),0,math.radians(35))
    scene = bpy.context.scene
    scene.render.engine = "BLENDER_EEVEE_NEXT" if "BLENDER_EEVEE_NEXT" in bpy.types.RenderSettings.bl_rna.properties["engine"].enum_items.keys() else "BLENDER_EEVEE"
    scene.render.resolution_x = 720
    scene.render.resolution_y = 1280
    scene.render.resolution_percentage = 100
    scene.render.image_settings.file_format = "PNG"
    scene.render.film_transparent = False
    scene.view_settings.view_transform = "AgX"
    scene.view_settings.look = "AgX - Medium High Contrast"
    scene.render.image_settings.color_depth = "8"
    scene.render.image_settings.color_mode = "RGB"

def main():
    parser = argparse.ArgumentParser()
    parser.add_argument("--output", required=True)
    argv = sys.argv[sys.argv.index("--")+1:] if "--" in sys.argv else []
    args = parser.parse_args(argv)
    output = Path(args.output)
    output.mkdir(parents=True, exist_ok=True)
    for kind in PALETTES:
        setup_scene(kind)
        bpy.context.scene.render.filepath = str(output / f"{kind}.png")
        bpy.ops.render.render(write_still=True)
        print(f"Rendered 3D environment: {kind}")

if __name__ == "__main__":
    main()
