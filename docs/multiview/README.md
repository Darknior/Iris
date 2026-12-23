# Iris resource tests

The optional [Enclosed views add-on](https://github.com/Darknior/CouchcraftOmegaIris/tree/lab-v0.3.0/addons/enclosed-views) passed a local play test with Complementary Unbound 5.10.1. It reduces solar work separately for each enclosed camera. The original shader remains available. The add-on and its generated pack are version-specific and independent of standard launcher updates.

### Uncapped four-camera follow-up

With the same terrain build and four simultaneous one-minute routes we compared cumulative Iris changes. Each entry is one run. OpenGL used XWayland and Vulkan used native Wayland. FPS cover the complete window, including stalls.

| Stage | OpenGL FPS | Vulkan FPS | OpenGL P99 ms | Vulkan P99 ms |
|---|---:|---:|---:|---:|
| 9 · Staged setup | 55.90 | 60.36 | 30.48 | 29.99 |
| 10 · Shared textures | 54.65 | 60.26 | 30.00 | 30.57 |
| 11 · Binding reuse | 49.37 | 64.06 | 35.57 | 25.83 |

The final Vulkan sample had shorter tail intervals while the OpenGL sample regressed. The ordering differs from earlier trials. Repeat before attributing either result to binding reuse. The patch still keeps view-dependent targets private.

[Full series and method](https://github.com/Darknior/CouchcraftOmegaIris/tree/lab-v0.3.0/docs/uncapped)

> [!IMPORTANT]
> All nine 22-second walks used SDL x11. Reprocessing the original traces reproduced the archived figures. Compare variants within one backend only. Vulkan throughput on XWayland can be constrained by swapchain acquisition even with VSync disabled. The 60-second Vulkan check also used x11. See the separate 60-second native retest above. The shader resource lifetime checks remain independent of this timing issue.

[Frame intervals, GPU and VRAM](backends.csv) · [Acquisition and final release counts](resources.csv)

A and D use independent resources. B pools textures and samplers. C adds binding reuse. R repeats C on OpenGL. The 22-second walks used a common starting world and four dry routes. The graph groups the backends for readability. CSV rows preserve test order. GPU and VRAM counters include the rest of the system.

In the final OpenGL build, each view acquired the same three PNG resources and five sampler entries. The last user released all eight. Vulkan used three PNG resources and six sampler entries. These counts describe pool entries, not total VRAM savings. Mutable surfaces, temporal history and shadow maps are private.

Run `python3 charts.py` with Matplotlib to render the chart. Compile PoolTest.java against the patched Iris and client classpath and run with assertions enabled. It covers distinct devices, 32 sampler keys, creation failures, final release and 500 four-view lifecycles.

- [x] Check acquisition and release on OpenGL and Vulkan.
- [x] Check the final JAR in a separate 60-second run on both backends.
- [ ] Repeat with different packs and GPUs before claiming a general speedup.
- [ ] Check repeated resource reloads and dimension changes in long sessions.
