package Gestion.Clinique.Samake.Caisse;

import Gestion.Clinique.Samake.Caisse.CaisseCentraleService.Detail;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;

/** Le reçu ne montre que ce que le patient a encore à payer. */
class ElementsAPayerTest {
    private static final Detail CONSULTATION = Detail.de("Consultation", 1, 2000), NFS = Detail.de("NFS", 1, 3000), GOUTTE = Detail.de("Goutte épaisse", 1, 1500);

    private static List<Detail> reste(List<Detail> elements, List<List<Detail>> avant, long assurance, long paye) {
        return ElementsAPayer.visibles(elements, ElementsAPayer.restes(elements, avant, assurance, paye));
    }

    @Test
    void uneAnalyseAjouteeApresLePaiementApparaitSeule() {
        assertEquals(List.of(CONSULTATION, NFS), reste(List.of(CONSULTATION, NFS), List.of(), 0, 0));
        assertEquals(List.of(NFS), reste(List.of(CONSULTATION, NFS), List.of(List.of(CONSULTATION)), 0, 2000));
        // Même si la facture range la nouvelle ligne en premier : le reçu d'avant dit ce qui a été payé.
        assertEquals(List.of(GOUTTE), reste(List.of(GOUTTE, CONSULTATION, NFS), List.of(List.of(CONSULTATION), List.of(CONSULTATION, NFS)), 0, 5000));
        assertEquals(List.of(), reste(List.of(CONSULTATION), List.of(List.of(CONSULTATION)), 0, 2000));
    }

    @Test
    void unAcompteLaisseLeSoldeEtLesNuitsSuivantes() {
        assertEquals(List.of(new Detail("NFS (solde)", null, null, 1000)), reste(List.of(CONSULTATION, NFS), List.of(), 0, 4000));
        // Première nuit et pansement payés, deux nuits de plus : seules les deux nuits sont à payer.
        Detail nuit = Detail.de("Nuitée · chambre 1", 1, 10_000), nuits = Detail.de("Nuitée · chambre 1", 3, 10_000), pansement = Detail.de("Pansement", 1, 5000);
        assertEquals(List.of(Detail.de("Nuitée · chambre 1", 2, 10_000)), reste(List.of(nuits, pansement), List.of(List.of(nuit, pansement)), 0, 15_000));
    }

    @Test
    void lAssurancePrendSaPartSansFausserLeReste() {
        // 80 % pris en charge : 400 FCFA versés ont réglé la consultation de 2 000 ; restent les 3 000 de NFS, dont 600 pour le patient.
        assertEquals(List.of(NFS), reste(List.of(CONSULTATION, NFS), List.of(List.of(CONSULTATION)), 4000, 400));
        assertEquals(List.of(), reste(List.of(CONSULTATION, NFS), List.of(), 5000, 1));
        long grand = 9_000_000_000L;
        assertEquals(grand / 2, reste(List.of(Detail.de("Séjour", 1, grand)), List.of(), grand / 2, grand / 4).get(0).montant());
    }

    @Test
    void unElementGratuitNeSAffichePas() {
        assertEquals(List.of(NFS), reste(List.of(Detail.de("Consultation prénatale", 1, 0), NFS), List.of(), 0, 0));
    }
}
