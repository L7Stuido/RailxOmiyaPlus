# RailxOmiyaPlus

This source corresponds to the [SS43 1.0.16-astra0925.71 pre-release](https://github.com/L7Stuido/RailxOmiyaPlus/releases/tag/v1.0.16-astra0925.71). The [Omiya vehicle API index](https://github.com/L7Stuido/OmiyaVehicle) covers vehicle fields, examples and cross-mod calls. Original code is licensed under [GPL-3.0-only](LICENSE). See the [licensing and third-party notices](LICENSING.md).

[中文介绍](README.zh-CN.md) · [Download the add-on](https://github.com/L7Stuido/RailxOmiyaPlus/releases/latest)

RailxOmiyaPlus is an add-on for RailX and Create on Minecraft Java Edition. It adds precise flexible-track adjustments, animated turnouts, and station platforms with working screen doors.

## In game

- Adjust track gradient, cant, height and horizontal offsets with the Create wrench.
- Build turnouts and double slips with moving blades, frogs, guard rails and animated point machines. Ctrl + right-click a turnout endpoint with the wrench to edit its north-up plan.
- Build platforms along curves. Screen doors support redstone, independently animated leaves, obstruction detection and imported Blockbench models.
- The .44 test release adds custom decks behind existing platform edges, independently placed curved canopies, and angled straight stairs and escalators. Name a canopy part `tube_light_01` to make it glow and light the platform below. Use a wrench to preview models in 3D and share them through the server. [Download .44](https://github.com/L7Stuido/RailxOmiyaPlus/releases/tag/1.0.16-astra0925.44) · [Model templates](modules/omiya-plus/models/station)
- Set separate LOD distances for ordinary tracks and turnouts. Turnouts cache stationary geometry in GPU vertex buffers and cull it by section. In the turnout client settings, 3D fasteners default to 40 blocks and rail seat overlays to 80 blocks. Platform rendering includes optional Distant Horizons integration.

[.47 glass escalators, station materials and SS43 platform doors](modules/omiya-plus/docs/STATION-v47.md)

[.46 station nodes, 3D items and Revelation shadow comparison](modules/omiya-plus/docs/STATION-v46.md)

[.45 station placement, escalator transport and rain shelter](modules/omiya-plus/docs/STATION-v45.md)

## Install

Use Minecraft **1.21.1**, Java **21**, NeoForge **21.1**, Create **6.0.10** and the official **RailX 0.2.0 build18**. Install the matching add-on JAR on the client and server alongside the dependencies required by RailX and Create.

Simurail is optional. The [.43 test release](https://github.com/L7Stuido/RailxOmiyaPlus/releases/tag/1.0.16-astra0925.43) supports **Simurail 0.1.6+mc1.21.1** and was tested with OmiyaSimurailPlus 1.0.33-1205. For Simurail 0.1.0, use [.42](https://github.com/L7Stuido/RailxOmiyaPlus/releases/tag/1.0.16-astra0925.42).

## Build

Place the official RailX JAR at `libs/railx-0.2.0-build.18.jar`, then run the Gradle wrapper from the repository root.

```sh
./gradlew :omiya-plus:test :omiya-plus:jar
```

On Windows, run `.\gradlew.bat :omiya-plus:test :omiya-plus:jar`. The output is in `modules/omiya-plus/build/libs/`. To use an existing copy of RailX elsewhere, pass `-PrailxOfficialJar=/path/to/railx-0.2.0-build.18.jar`. Some integration checks require local copies of optional mods or the PH resource pack.

On the tested Chinese Windows installation, Gradle's test worker could not find compiled test classes under a Chinese checkout path with its default encoding. Adding `'-Dorg.gradle.jvmargs=-Dfile.encoding=GBK'` to the PowerShell command allowed the worker to resolve that path.

[Turnout renderer benchmarks (.42)](modules/omiya-plus/docs/RENDER-v42.md) · [Screen-door lighting (.41)](modules/omiya-plus/docs/RENDER-v41.md)
