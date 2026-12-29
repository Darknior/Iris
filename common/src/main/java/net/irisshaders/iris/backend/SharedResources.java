package net.irisshaders.iris.backend;

import java.util.HashMap;
import java.util.IdentityHashMap;
import java.util.Map;
import java.util.function.BiConsumer;
import net.irisshaders.iris.gl.sampler.GlSampler;

/** Share immutable resources across live views of one device. Never stores frame state. */
public final class SharedResources<K, V> {
	private static final boolean TRACE = Boolean.getBoolean("lab.traceResources");
	private final IdentityHashMap<Object, Map<K, Entry<V>>> devices = new IdentityHashMap<>();
	private final String name;

	private static final class Entry<V> {
		final V value;
		int users = 1;

		Entry(V value) {
			this.value = value;
		}
	}

	public SharedResources(String name) {
		this.name = name;
	}

	@FunctionalInterface
	public interface Factory<K, V, E extends Exception> {
		V create(K key) throws E;
	}

	public synchronized <E extends Exception> V retain(Object device, K key, Factory<K, V, E> factory) throws E {
		var table = devices.get(device);
		var entry = table == null ? null : table.get(key);
		if (entry == null) {
			entry = new Entry<>(factory.create(key));
			if (table == null) {
				table = new HashMap<>();
				devices.put(device, table);
			}
			table.put(key, entry);
		} else {
			entry.users++;
		}
		if (TRACE) System.out.println("SHARED " + name + " users=" + entry.users);
		return entry.value;
	}

	public synchronized void release(Object device, K key, BiConsumer<K,V> destroy) {
		var table = devices.get(device);
		var entry = table.get(key);
		if (--entry.users != 0) return;
		table.remove(key);
		if (table.isEmpty()) devices.remove(device);
		if (TRACE) System.out.println("SHARED " + name + " freed");
		destroy.accept(key, entry.value);
	}

	public static int index(GlSampler.Description d) {
		return (d.linear() ? 1 : 0) | (d.linearMips() ? 2 : 0) | (d.mipmapped() ? 4 : 0)
			| (d.hardwareShadow() ? 8 : 0) | (d.clamp() ? 16 : 0);
	}
}
