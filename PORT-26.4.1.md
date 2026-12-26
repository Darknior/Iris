# Couchcraft rendering on 26.4.1

This test branch ports the multi-view changes to the upstream 26.4 renderer. Each view retains its own pipeline and shadows. Shared pack resources have a separate lifetime so closing one view does not dispose resources used by another. Vulkan keeps the upstream binding plan and storage images. The overlay for Iris 1.12.5 also keeps the particle state setter used by the distributed mod.

Rebuild the matching Sodium, Couchcraft and Iris set with Bato-Minecraft's tools/iris/build.sh. Test both graphics backends with rapid guest joins. The performance figures in the Bato test report measure the entire pack.
