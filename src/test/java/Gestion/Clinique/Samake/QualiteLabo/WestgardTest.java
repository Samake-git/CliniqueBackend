package Gestion.Clinique.Samake.QualiteLabo;

import Gestion.Clinique.Samake.QualiteLabo.MesureControle.Statut;
import org.junit.jupiter.api.Test;

import java.math.BigDecimal;
import java.util.Collections;
import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

class WestgardTest {
    @Test
    void reglesSimples() {
        assertEquals(Statut.ACCEPTE, Westgard.evaluer(0.5, List.of()).statut());
        assertEquals(new Westgard.Evaluation(Statut.ALERTE, List.of("1-2s")), Westgard.evaluer(2.5, List.of()));
        assertEquals(List.of("1-3s"), Westgard.evaluer(-3.2, List.of()).regles());
        assertEquals(Statut.REJETE, Westgard.evaluer(3.01, List.of(0.1)).statut());
    }

    @Test
    void reglesSurLaSerie() {
        assertEquals(List.of("2-2s"), Westgard.evaluer(2.3, List.of(0.2, 2.1)).regles());
        assertEquals(List.of("2-2s"), Westgard.evaluer(-2.3, List.of(-2.05)).regles());
        assertEquals(List.of("R-4s"), Westgard.evaluer(2.3, List.of(-2.4)).regles());
        assertEquals(List.of("4-1s"), Westgard.evaluer(1.5, List.of(1.2, 1.1, 1.3)).regles());
        assertEquals(Statut.ACCEPTE, Westgard.evaluer(1.5, List.of(1.2, 0.5, 1.3)).statut());
        assertEquals(List.of("10x"), Westgard.evaluer(-0.4, Collections.nCopies(9, -0.3)).regles());
        assertEquals(Statut.ACCEPTE, Westgard.evaluer(-0.4, Collections.nCopies(8, -0.3)).statut());
        assertEquals(List.of("1-3s", "2-2s", "4-1s"), Westgard.evaluer(3.5, List.of(1.5, 1.4, 2.2)).regles());
    }

    @Test
    void statistiquesDeLevelJennings() {
        var stats = QualiteLaboratoire.statistiques(List.of(new BigDecimal("1.00"), new BigDecimal("1.10"), new BigDecimal("0.90")),
                new BigDecimal("1.00"));
        assertEquals(3, stats.n());
        assertEquals(0, new BigDecimal("1").compareTo(stats.moyenne()));
        assertEquals(0, new BigDecimal("0.1").compareTo(stats.ecartType()));
        assertEquals(0, new BigDecimal("10").compareTo(stats.cv()));
        assertEquals(0, BigDecimal.ZERO.compareTo(stats.biais()));
        assertEquals(0, QualiteLaboratoire.statistiques(List.of(), BigDecimal.ONE).n());
    }
}
