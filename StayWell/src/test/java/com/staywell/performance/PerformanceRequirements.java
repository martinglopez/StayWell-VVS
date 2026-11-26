package com.staywell.performance;

/**
 * Requisitos de rendimiento (el proyecto no define ninguno, los fijamos nosotros):
 * <ul>
 * <li>RNF-01 (unidad): media por llamada < {@value #UNIT_MAX_AVG_MS} ms con hasta 1000 elementos.</li>
 * <li>RNF-02 (integración, con BD): media por llamada < {@value #INTEGRATION_MAX_AVG_MS} ms con hasta 1000 elementos.</li>
 * <li>RNF-03 (integración): como mucho {@value #MAX_SQL_STATEMENTS} sentencias SQL por llamada (sin N+1).</li>
 * </ul>
 */
final class PerformanceRequirements {

	static final double UNIT_MAX_AVG_MS = 20.0;
	static final double INTEGRATION_MAX_AVG_MS = 250.0;
	static final long MAX_SQL_STATEMENTS = 5;

	private PerformanceRequirements() {
	}
}
