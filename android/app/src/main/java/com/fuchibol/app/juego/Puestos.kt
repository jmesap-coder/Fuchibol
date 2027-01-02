package com.fuchibol.app.juego

/** A qué lleva un puesto de la tabla; de ella sale el color. [Tramo.directo] separa el cupo directo del que pasa por una fase previa. */
enum class Zona { ORO, PLATA, BRONCE, SUBE, SIGUE, PELIGRO, BAJA }

class Tramo(val desde: Int, val hasta: Int, val zona: Zona, val texto: String, val directo: Boolean = true)

/** Puestos que dan algo en una tabla, con la nota que los aclara. [rige] es el primer día en que valen. */
class Puestos(val tramos: List<Tramo>, val nota: String? = null, private val rige: Int = 0) {
    fun de(puesto: Int) = tramos.firstOrNull { puesto in it.desde..it.hasta }
    private fun vale(dia: Int) = dia >= rige

    companion object {
        private const val COPAS_UEFA = "El campeón de la copa local y los clubes que ganan títulos europeos pueden mover estos cupos."
        private fun ch(a: Int, b: Int = a) = Tramo(a, b, Zona.ORO, "Champions League")
        private fun pch(a: Int, b: Int = a) = Tramo(a, b, Zona.ORO, "Previa de Champions", false)
        private fun eu(a: Int, b: Int = a) = Tramo(a, b, Zona.PLATA, "Europa League")
        private fun peu(a: Int, b: Int = a) = Tramo(a, b, Zona.PLATA, "Previa de Europa League", false)
        private fun co(a: Int, b: Int = a) = Tramo(a, b, Zona.BRONCE, "Previa de Conference", false)
        private fun as_(a: Int, b: Int = a) = Tramo(a, b, Zona.SUBE, "Asciende")
        private fun pas(a: Int, b: Int = a) = Tramo(a, b, Zona.SUBE, "Playoff de ascenso", false)
        private fun re(a: Int, b: Int = a) = Tramo(a, b, Zona.BAJA, "Repechaje por no descender", false)
        private fun de(a: Int, b: Int = a) = Tramo(a, b, Zona.BAJA, "Desciende")
        private fun pasa(a: Int, b: Int, t: String) = Tramo(a, b, Zona.SIGUE, t)
        private fun baja(a: Int, b: Int, t: String) = Tramo(a, b, Zona.PELIGRO, t, false)
        private fun p(vararg t: Tramo, nota: String? = null, rige: Int = 0) = Puestos(t.toList(), nota, rige)
        private const val PARTIDA = "Después de la fase regular la liga se divide en grupos. Ahí se reparten los cupos a las copas y el descenso."

        private val LIGAS = mapOf(
            "E0" to p(ch(1, 4), eu(5), de(18, 20), nota = COPAS_UEFA),
            "SP1" to p(ch(1, 5), eu(6), co(7), de(18, 20), nota = COPAS_UEFA),
            "I1" to p(ch(1, 4), eu(5, 6), co(7), de(18, 20), nota = COPAS_UEFA),
            "D1" to p(ch(1, 4), eu(5, 6), co(7), re(16), de(17, 18), nota = COPAS_UEFA),
            "F1" to p(ch(1, 3), pch(4), eu(5, 6), co(7), re(16), de(17, 18), nota = COPAS_UEFA),
            "N1" to p(ch(1, 2), pch(3), peu(4), co(5), re(16), de(17, 18), nota = COPAS_UEFA),
            "P1" to p(ch(1), pch(2), peu(3), co(4), re(16), de(17, 18), nota = COPAS_UEFA),
            "T1" to p(ch(1), pch(2), peu(3), co(4), de(16, 18), nota = COPAS_UEFA),
            "NOR" to p(pch(1, 2), peu(3), co(4), re(14), de(15, 16), nota = COPAS_UEFA),
            "SWE" to p(pch(1), co(2, 3), re(14), de(15, 16), nota = COPAS_UEFA),
            "IRL" to p(pch(1), co(2, 3), re(9), de(10), nota = COPAS_UEFA),
            "POL" to p(pch(1, 2), peu(3), co(4), de(16, 18), nota = COPAS_UEFA),
            "SC0" to p(pch(1, 2), co(3, 4), re(11), de(12), nota = "Tras 33 fechas la liga se parte en dos grupos de seis. $COPAS_UEFA"),
            "SUI" to p(pch(1), co(2, 3), re(11), de(12), nota = "Tras 33 fechas la liga se parte en dos grupos de seis. $COPAS_UEFA"),
            "B1" to p(pasa(1, 6, "Playoff por el título"), Tramo(7, 12, Zona.BRONCE, "Playoff europeo", false), baja(13, 16, "Playoff por no descender"), nota = PARTIDA),
            "AUT" to p(pasa(1, 6, "Grupo por el título"), baja(7, 12, "Grupo por no descender"), nota = PARTIDA),
            "DEN" to p(pasa(1, 6, "Grupo por el título"), baja(7, 12, "Grupo por no descender"), nota = PARTIDA),
            "FIN" to p(pasa(1, 6, "Grupo por el título"), baja(7, 12, "Grupo por no descender"), nota = PARTIDA),
            "ROM" to p(pasa(1, 6, "Playoff por el título"), baja(7, 16, "Grupo por no descender"), nota = "Al dividirse la liga, los puntos se reducen a la mitad."),
            "G1" to p(pasa(1, 4, "Playoff por el título"), Tramo(5, 8, Zona.BRONCE, "Playoff europeo", false), baja(9, 14, "Playoff por no descender"), nota = PARTIDA),
            "RUS" to p(re(13, 14), de(15, 16), nota = "Los clubes rusos están suspendidos de las copas europeas."),
            "E1" to p(as_(1, 2), pas(3, 8), de(22, 24)), "E2" to p(as_(1, 2), pas(3, 6), de(21, 24)), "E3" to p(as_(1, 3), pas(4, 7), de(23, 24)), "EC" to p(as_(1), pas(2, 7), de(21, 24)),
            "SC1" to p(as_(1), pas(2, 4), re(9), de(10)), "SC2" to p(as_(1), pas(2, 4), re(9), de(10)), "SC3" to p(as_(1), pas(2, 4), re(10)),
            "SP2" to p(as_(1, 2), pas(3, 6), de(19, 22)), "I2" to p(as_(1, 2), pas(3, 8), re(16, 17), de(18, 20)),
            "D2" to p(as_(1, 2), pas(3), re(16), de(17, 18)), "F2" to p(as_(1, 2), pas(3, 5), re(16), de(17, 18)),
            "COL" to p(pasa(1, 8, "Cuadrangulares"), nota = "Los dos campeones del año van a la fase de grupos de la Libertadores. Los dos mejores de la reclasificación, que suma todo el año, van a la previa, y los tres siguientes a la Sudamericana. El descenso se decide por promedios."),
            "BRA" to p(Tramo(1, 4, Zona.ORO, "Libertadores"), Tramo(5, 5, Zona.ORO, "Previa de Libertadores", false), Tramo(6, 11, Zona.PLATA, "Sudamericana"), de(17, 20), nota = "Si un club ya clasificado gana la Copa do Brasil, la Libertadores o la Sudamericana, su cupo pasa al siguiente."),
            "ARG" to p(pasa(1, 16, "Octavos de final"), nota = "Las copas se reparten por la tabla anual y los campeones. Descienden dos: el último de la anual y el peor promedio.", rige = 20819),
            "MEX" to p(pasa(1, 8, "Liguilla")), "USA" to p(pasa(1, 8, "Playoffs"), rige = 20819, nota = "Clasifican ocho por conferencia."),
            "CHN" to p(Tramo(1, 1, Zona.ORO, "Champions de Asia"), Tramo(2, 2, Zona.PLATA, "Champions de Asia 2"), de(15, 16), nota = "El campeón de la copa local también da cupo."),
            "JAP" to p(Tramo(1, 3, Zona.ORO, "Champions de Asia"), Tramo(4, 5, Zona.ORO, "Previa de Champions de Asia", false), de(18, 20), rige = 20635, nota = "El ganador de la Copa del Emperador va a la Champions de Asia 2."),
        )
        private val UEFA = p(pasa(1, 8, "Octavos"), Tramo(9, 24, Zona.SUBE, "Repechaje", false))
        private val COPAS = mapOf("UCL" to UEFA, "UEL" to UEFA, "UECL" to UEFA,
            "LIB" to p(pasa(1, 2, "Octavos"), Tramo(3, 3, Zona.PLATA, "Repechaje de la Sudamericana", false)), "SUD" to p(pasa(1, 1, "Octavos"), Tramo(2, 2, Zona.SUBE, "Repechaje", false)),
            "ACL" to p(pasa(1, 8, "Octavos")), "AC2" to p(pasa(1, 2, "Octavos")), "CAF" to p(pasa(1, 2, "Cuartos")), "LGC" to p(pasa(1, 4, "Cuartos")), "CWC" to p(pasa(1, 2, "Octavos")),
            "SLC" to p(pasa(1, 1, "Octavos"), Tramo(2, 2, Zona.SUBE, "Pasan los tres mejores", false), nota = "Si empatan hay penales, y quien los gana suma un punto más. Los clubes que juegan copas europeas entran en octavos."))

        /** Hasta 2026 la MLS clasificaba a nueve por conferencia. */
        private val MLS_2026 = p(pasa(1, 7, "Playoffs"), Tramo(8, 9, Zona.SIGUE, "Repechaje", false), nota = "Clasifican nueve por conferencia.")
        /** Conferencia Este de la MLS; los demás son del Oeste. */
        private val ESTE = setOf("USA|Atlanta Utd", "USA|CF Montreal", "USA|Charlotte", "USA|Chicago Fire", "USA|Columbus Crew", "USA|DC United", "USA|FC Cincinnati", "USA|Inter Miami", "USA|Nashville SC", "USA|New England Revolution", "USA|New York City", "USA|New York Red Bulls", "USA|Orlando City", "USA|Philadelphia Union", "USA|Toronto FC")
        fun zonaDe(div: String, clave: String): String = if (div == "USA") (if (clave in ESTE) "Conferencia Este" else "Conferencia Oeste") else ""

        /** Puestos vigentes en la fecha de la tabla, o null si esa temporada se jugó con otras reglas. */
        fun liga(div: String, dia: Int? = null): Puestos? = LIGAS[div]?.let { if (dia == null || it.vale(dia)) it else if (div == "USA") MLS_2026 else null }
        fun copa(cod: String) = COPAS[cod]
    }
}
