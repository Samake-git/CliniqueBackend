package Gestion.Clinique.Samake.Model;

import org.junit.jupiter.api.Test;

import static Gestion.Clinique.Samake.Model.ReferenceLaboratoire.Classement.*;
import static Gestion.Clinique.Samake.Model.ReferenceLaboratoire.TypeReference.*;
import static org.junit.jupiter.api.Assertions.assertEquals;

class ReferenceLaboratoireTest {
    @Test
    void compareDesBornesInclusivesSansArrondirLesDecimales() {
        var reference = new ReferenceLaboratoire("Paramètre fictif", null, null, null, QUANTITATIVE,
                "2.01", "6", "1", "9.5", null, "Procédure de test");
        assertEquals(DANS_REFERENCE, reference.classer("2,01"));
        assertEquals(DANS_REFERENCE, reference.classer("6.0"));
        assertEquals(BAS, reference.classer("2,0099"));
        assertEquals(HAUT, reference.classer("6,001"));
        assertEquals(CRITIQUE_BAS, reference.classer("1"));
        assertEquals(CRITIQUE_HAUT, reference.classer("9,5"));
        assertEquals(A_VERIFIER, reference.classer("< 1"));
    }

    @Test
    void distingueLeQualitatifDesReferencesTextuelles() {
        var qualitatif = new ReferenceLaboratoire("Paramètre fictif", null, null, null, QUALITATIVE,
                null, null, null, null, "Aspect attendu", "Procédure de test");
        assertEquals(DANS_REFERENCE, qualitatif.classer(" ASPECT  ATTENDU "));
        assertEquals(HORS_REFERENCE, qualitatif.classer("Autre aspect"));
        var texte = new ReferenceLaboratoire("Paramètre fictif", null, "Norme libre", null, null,
                null, null, null, null, null, null);
        assertEquals(NON_CLASSE, texte.classer("Norme libre"));
    }
}
