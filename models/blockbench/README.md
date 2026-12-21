# Blockbench modeling guide

Choose geometry by the shape and the viewing distance in Minecraft.

- Use **meshes** for rounded shells, microphone grilles, fan blades and wheels. Follow the silhouette with connected rings. Put logos, fine grooves and printed seams on the texture. See [HyperBlock](peripherals/hyperblock_mouse.bbmodel).
- Use **cuboids** for flat panels, desk tops, keycaps and case walls. Omit fully buried faces. Check the underside and the inventory view before removing faces.
- For a **hybrid** model, use cuboids for the chassis and meshes for curved details. Check the specific exporter path before combining them. Keep moving parts separate from stationary geometry.

## Export and check

The peripheral exporter uses a single embedded texture. Apply mesh rotations before export. Keep outward winding, UVs on every corner and three or four vertices per face. A triangle occupies one padded quad in the game mesh. Compare exported face counts, including cuboids, at the same scale.

Run `python tools/peripherals.py` from the project root, inspect the generated changes, then run `./build.ps1` and `python src/test/workstation.py`. Use `./src/test/preview.ps1 -Peripherals -Out build/device-review` with a fresh output directory and your Fabric profile to compare mouse and microphone views in Minecraft. Check docked placement, texture seams, lights and controls before publishing.
