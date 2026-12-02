package com.staywell.performance;

/*
 * Requisitos de rendimiento. El proyecto no tiene ninguno, así que los fijamos nosotros:
 * RNF-01 (unidad): media por llamada menor de 20 ms con hasta 1000 elementos.
 * RNF-02 (integración, con BD): media por llamada menor de 250 ms con hasta 1000 elementos.
 * RNF-03 (integración): como mucho 5 sentencias SQL por llamada (sin N+1).
 */
final class PerformanceRequirements {

	static final double UNIT_MAX_AVG_MS = 20.0;
	static final double INTEGRATION_MAX_AVG_MS = 250.0;
	static final long MAX_SQL_STATEMENTS = 5;

	private PerformanceRequirements() {
	}
}
