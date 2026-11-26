package com.staywell.performance;

import java.io.IOException;
import java.io.StringWriter;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardOpenOption;
import java.util.Locale;
import java.util.Map;
import java.util.function.Supplier;

import etm.core.aggregation.Aggregate;
import etm.core.configuration.BasicEtmConfigurator;
import etm.core.configuration.EtmManager;
import etm.core.monitor.EtmMonitor;
import etm.core.monitor.EtmPoint;
import etm.core.renderer.SimpleTextRenderer;

/**
 * Medidas con JETM: calentamiento sin medir y luego N iteraciones medidas.
 * Resultados en target/jetm/.
 */
public final class JetmSupport {

	private static final Path OUTPUT_DIR = Path.of("target", "jetm");
	private static final EtmMonitor MONITOR;

	static {
		BasicEtmConfigurator.configure(true);
		MONITOR = EtmManager.getEtmMonitor();
		MONITOR.start();
	}

	private JetmSupport() {
	}

	public static Aggregate measure(String name, int warmup, int iterations, Supplier<Runnable> prepared) {
		for (int i = 0; i < warmup; i++) {
			prepared.get().run();
		}
		MONITOR.reset(name);
		for (int i = 0; i < iterations; i++) {
			Runnable action = prepared.get();
			EtmPoint point = MONITOR.createPoint(name);
			try {
				action.run();
			} finally {
				point.collect();
			}
		}
		Aggregate aggregate = aggregateOf(name);
		appendCsv(aggregate);
		return aggregate;
	}

	private static Aggregate aggregateOf(String name) {
		Aggregate[] holder = new Aggregate[1];
		MONITOR.render(points -> holder[0] = (Aggregate) ((Map<?, ?>) points).get(name));
		return holder[0];
	}

	private static void appendCsv(Aggregate a) {
		try {
			Files.createDirectories(OUTPUT_DIR);
			Path csv = OUTPUT_DIR.resolve("jetm-results.csv");
			if (Files.notExists(csv)) {
				Files.writeString(csv, "measure;iterations;avg_ms;min_ms;max_ms\n");
			}
			String row = String.format(Locale.ROOT, "%s;%d;%.4f;%.4f;%.4f%n", a.getName(), a.getMeasurements(),
					a.getAverage(), a.getMin(), a.getMax());
			Files.writeString(csv, row, StandardOpenOption.APPEND);
		} catch (IOException e) {
			throw new IllegalStateException("No se pudo escribir el CSV de JETM", e);
		}
	}

	public static void writeReport(String fileName) {
		StringWriter out = new StringWriter();
		MONITOR.render(new SimpleTextRenderer(out, Locale.ROOT));
		try {
			Files.createDirectories(OUTPUT_DIR);
			Files.writeString(OUTPUT_DIR.resolve(fileName + ".txt"), out.toString());
		} catch (IOException e) {
			throw new IllegalStateException("No se pudo escribir el informe de JETM", e);
		}
		System.out.println(out);
	}
}
