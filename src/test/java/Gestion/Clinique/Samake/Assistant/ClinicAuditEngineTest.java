package Gestion.Clinique.Samake.Assistant;

import Gestion.Clinique.Samake.Assistant.ClinicAuditEngine.*;
import Gestion.Clinique.Samake.Assistant.EntityExtractor.Reponse;
import Gestion.Clinique.Samake.Model.ModuleStructure;
import org.junit.jupiter.api.Test;

import java.time.LocalDate;
import java.util.EnumSet;
import java.util.HashMap;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.*;

class ClinicAuditEngineTest {
    private final ClinicAuditEngine moteur = new ClinicAuditEngine();

    private static DonneesAudit complete() {
        return new DonneesAudit("CLINIQUE", true, true, true, true, true, true,
            EnumSet.of(ModuleStructure.ACCUEIL, ModuleStructure.CONSULTATIONS, ModuleStructure.PHARMACIE), true, LocalDate.of(2027, 6, 30),
            6, Map.of("ADMIN", 1L, "CAISSIER", 1L, "MEDECIN", 2L, "RECEPTIONNISTE", 2L, "PATIENT", 40L), 2, 0, 4, 1, 40, 0,
            10_000L, 5, 20, 1, 0);
    }

    private static Map<String, Reponse> toutOui(DonneesAudit d, ClinicAuditEngine m) {
        Map<String, Reponse> r = new HashMap<>();
        m.questions(d).forEach(q -> r.put(q.code(), Reponse.OUI));
        return r;
    }

    @Test
    void structureExemplaire() {
        DonneesAudit d = complete();
        Diagnostic diag = moteur.evaluer(d, toutOui(d, moteur));
        assertEquals(100, diag.score());
        assertEquals("Bon", diag.niveau());
        assertEquals(100, diag.couverture());
        assertEquals(0, diag.ecarts());
        assertTrue(diag.actionsPrioritaires().isEmpty());
        assertTrue(diag.constats().stream().filter(c -> c.code().equals("JUSTIFICATIFS")).findFirst().orElseThrow().preuve()
            .contains("19 sur 20"), "la preuve cite les chiffres réels");
    }

    @Test
    void sansReponsesLesPointsDeclaresRestentNonEvalues() {
        Diagnostic diag = moteur.evaluer(complete(), Map.of());
        assertEquals(100, diag.score(), "rien n'est compté contre la structure faute de réponse");
        assertTrue(diag.couverture() < 100);
        assertEquals(moteur.questions(complete()).size(), diag.nonEvalues());
        assertTrue(diag.constats().stream().filter(c -> c.source() == Source.DECLAREE).allMatch(c -> c.resultat() == Resultat.NON_EVALUE));
    }

    @Test
    void ecartCritiquePrioritaireEtNiveauPlafonne() {
        DonneesAudit d = complete();
        Map<String, Reponse> r = toutOui(d, moteur);
        r.put("DECHETS", Reponse.NON);
        r.put("INCENDIE", Reponse.NON);
        Diagnostic diag = moteur.evaluer(d, r);
        assertEquals("DECHETS", diag.actionsPrioritaires().get(0).code(), "le critique passe avant le reste");
        assertEquals("INCENDIE", diag.actionsPrioritaires().get(1).code());
        assertTrue(diag.score() >= 85);
        assertEquals("À améliorer", diag.niveau(), "un écart critique empêche le niveau « Bon »");
    }

    @Test
    void reponseJeNeSaisPasNeComptePasCommeConforme() {
        DonneesAudit d = complete();
        Map<String, Reponse> r = toutOui(d, moteur);
        r.put("STERILISATION", Reponse.NE_SAIT_PAS);
        Constat c = moteur.evaluer(d, r).constats().stream().filter(x -> x.code().equals("STERILISATION")).findFirst().orElseThrow();
        assertEquals(Resultat.NON_EVALUE, c.resultat());
    }

    @Test
    void reglesSelonLesModulesEtLeType() {
        DonneesAudit pharmacie = new DonneesAudit("PHARMACIE", true, true, true, false, false, false, EnumSet.of(ModuleStructure.PHARMACIE),
            false, null, 1, Map.of("ADMIN", 1L), 0, 0, 0, 0, 0, 0, null, 0, 0, 0, 3);
        var codes = moteur.evaluer(pharmacie, Map.of()).constats().stream().map(Constat::code).toList();
        assertFalse(codes.contains("SOIGNANTS_ORDRE"), "pas de médecin exigé sans module Consultations");
        assertFalse(codes.contains("TARIFS"));
        assertFalse(codes.contains("STERILISATION"));
        assertTrue(codes.contains("FROID"));
        Diagnostic diag = moteur.evaluer(pharmacie, Map.of());
        assertEquals("Insuffisant", diag.niveau());
        assertEquals("AGREMENT", diag.actionsPrioritaires().get(0).code());
    }

    @Test
    void rienAEvaluer() {
        DonneesAudit vide = new DonneesAudit(null, false, false, false, false, false, false, EnumSet.noneOf(ModuleStructure.class), false,
            null, 0, Map.of(), 0, 0, 0, 0, 0, 0, null, 0, 0, 0, 0);
        assertNotNull(moteur.evaluer(vide, null).score(), "les points vérifiés suffisent à calculer un score");
    }

    @Test
    void guideDuPromoteur() {
        DonneesAudit d = new DonneesAudit("CABINET", true, false, true, false, true, true, EnumSet.of(ModuleStructure.ACCUEIL), true, null,
            1, Map.of("ADMIN", 1L), 0, 0, 0, 0, 0, 0, null, 0, 0, 0, 0);
        Guide g = moteur.guide(d);
        assertEquals("Coordonnées de la structure complètes", g.prochaineEtape().libelle(), "les étapes suivent l'ordre de mise en place");
        assertEquals("A_FAIRE", g.prochaineEtape().etat());
        assertEquals("/structure", g.prochaineEtape().lien());
        assertTrue(g.progression() > 0 && g.progression() < 100);
        assertEquals("Identité et autorisation", g.phases().get(0).titre());
        assertTrue(g.phases().stream().flatMap(p -> p.etapes().stream()).anyMatch(e -> e.etat().equals("PLUS_TARD")));
    }
}
