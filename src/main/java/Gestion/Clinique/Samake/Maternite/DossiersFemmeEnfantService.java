package Gestion.Clinique.Samake.Maternite;

import Gestion.Clinique.Samake.Maternite.FicheObstetricaleService.Antecedents;
import Gestion.Clinique.Samake.Model.Patient;
import Gestion.Clinique.Samake.Repository.PatientRepository;
import Gestion.Clinique.Samake.Vaccination.VaccinationService;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

import java.time.Instant;
import java.time.LocalDate;
import java.time.Period;
import java.util.List;
import java.util.Optional;

/**
 * Deux dossiers lisibles d'un coup d'œil :
 *  - le dossier de la femme : identité, groupe sanguin et dépistages, antécédents obstétricaux, toutes ses grossesses, ses enfants
 *    nés ici et sa planification familiale ;
 *  - le dossier de l'enfant : sa naissance (mesures, Apgar, soins), sa mère, la délivrance, ses consultations postnatales et ses vaccins.
 */
@Service
public class DossiersFemmeEnfantService {
    public record Biologie(String groupeSanguin, String rhesus, String testEmmel, String electrophorese, String serologieVih, String source) { }
    public record EnfantNe(Long id, Long patientId, String numeroDossier, int rang, String sexe, String issue, Integer poids, Instant neLe,
                           Long grossesseId, Integer apgar5) { }
    public record DossierFemme(Long patientId, String nom, String numeroDossier, Integer age, LocalDate dateNaissance, String telephone,
                               String adresse, String profession, String ethnie, String contactUrgence, Biologie biologie, Antecedents antecedents,
                               List<MaterniteService.Resume> grossesses, List<EnfantNe> enfants, int consultationsPf, String methodePf,
                               LocalDate prochainRendezVousPf, boolean grossesseEnCours) { }
    public record Mesures(Integer poids, Double taille, Double perimetreCranien, Double perimetreThoracique, Double temperature, Integer apgar1,
                          Integer apgar5, Integer apgar10) { }
    public record Soins(boolean reanimation, boolean allaitementPrecoce, boolean vitamineK, Boolean sechage, Boolean peauAPeau,
                        Boolean soinsCordon, Boolean soinsYeux, Boolean bcg, Boolean polio0, Boolean hepatiteB0, Boolean prophylaxieArv,
                        Boolean refere) { }
    public record Visite(LocalDate faiteLe, int joursApres, Integer poids, Double temperature, String cordon, Boolean ictere,
                         Boolean vaccinsAJour, String etat) { }
    public record Vaccins(int faites, int enRetard, boolean complet, LocalDate prochainRendezVous) { }
    public record DossierEnfant(Long id, Long patientId, String nom, String numeroDossier, int rang, String sexe, String issue, Instant neLe,
                                int ageGestationnelJours, String modeAccouchement, String presentation, Mesures mesures, Soins soins,
                                Boolean bosseSeroSanguine, String lesionsTraumatiques, String malformation, String observations,
                                Long mereId, String mere, String numeroDossierMere, String telephoneMere, Long grossesseId,
                                String numeroDossierObstetrical, String accoucheur, String cordon, List<Visite> visites, Vaccins vaccins,
                                List<String> pointsAttention) { }

    @Autowired private PatientRepository patients;
    @Autowired private MaterniteService maternite;
    @Autowired private FicheObstetricaleService fichesService;
    @Autowired private FicheObstetricaleRepository fiches;
    @Autowired private NouveauNeRepository nouveauNes;
    @Autowired private ConsultationPfRepository pfs;
    @Autowired private ConsultationPostnataleRepository cpons;
    @Autowired private VaccinationService vaccination;

    @Transactional(readOnly = true)
    public DossierFemme femme(Long patientId) {
        Patient p = patients.findById(patientId).orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Patiente introuvable."));
        Biologie bio = fiches.dePatiente(patientId).stream().findFirst()
                .map(f -> new Biologie(f.getGroupeSanguin() == null ? p.getGroupeSanguin() : f.getGroupeSanguin().name(),
                        f.getRhesus() == null ? null : f.getRhesus() == FicheObstetricale.Rhesus.POSITIF ? "+" : "−",
                        f.getTestEmmel() == null ? null : f.getTestEmmel().name(), f.getElectrophorese(),
                        f.getSerologieVih() == null ? null : f.getSerologieVih().name(), "Dossier obstétrical " + f.getNumero()))
                .orElse(new Biologie(p.getGroupeSanguin(), null, null, null, null, p.getGroupeSanguin() == null ? null : "Fiche patient"));
        List<MaterniteService.Resume> grossesses = maternite.dePatiente(patientId);
        List<EnfantNe> enfants = nouveauNes.deLaMere(patientId).stream().map(n -> new EnfantNe(n.getId(),
                n.getPatient() == null ? null : n.getPatient().getId(), n.getPatient() == null ? null : n.getPatient().getNumeroDossier(),
                n.getRang(), n.getSexe().name(), n.getIssue().name(), n.getPoids(), n.getAccouchement().getSurvenuLe(),
                n.getAccouchement().getGrossesse().getId(), n.getApgar5())).toList();
        List<ConsultationPf> pf = pfs.findByPatient_IdOrderByFaiteLeAscIdAsc(patientId).stream().filter(c -> c.getAnnuleLe() == null).toList();
        ConsultationPf derniere = pf.isEmpty() ? null : pf.get(pf.size() - 1);
        String urgence = p.getContactUrgenceNom() == null ? null : p.getContactUrgenceNom()
                + (p.getContactUrgenceTelephone() == null ? "" : " · " + p.getContactUrgenceTelephone());
        return new DossierFemme(p.getId(), FicheObstetricaleService.nomPatiente(p), p.getNumeroDossier(), FicheObstetricaleService.age(p),
                p.getDateNaissance(), p.getPhone(), p.getAdresse(), p.getProfession(), p.getEthenie(), urgence, bio,
                fichesService.antecedents(patientId), grossesses, enfants, pf.size(), derniere == null ? null : derniere.getMethode().libelle,
                derniere == null ? null : derniere.getProchainRendezVous(),
                grossesses.stream().anyMatch(g -> g.statut() == Grossesse.Statut.EN_COURS));
    }

    // Pas en lecture seule : la première consultation du carnet crée le calendrier vaccinal de la structure.
    @Transactional
    public DossierEnfant enfant(Long nouveauNeId) {
        NouveauNe n = nouveauNes.findById(nouveauNeId).orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Enfant introuvable."));
        return construire(n);
    }

    /** Dossier de naissance à partir du dossier patient de l'enfant (lien depuis le carnet de vaccination ou la fiche patient). */
    // Pas en lecture seule : la première consultation du carnet crée le calendrier vaccinal de la structure.
    @Transactional
    public DossierEnfant enfantDuPatient(Long patientId) {
        return construire(nouveauNes.findFirstByPatient_Id(patientId)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Cet enfant n'est pas né dans la structure.")));
    }

    private DossierEnfant construire(NouveauNe n) {
        Accouchement a = n.getAccouchement();
        Grossesse g = a.getGrossesse();
        Patient mere = g.getPatient();
        Optional<FicheObstetricale> fiche = fiches.findByGrossesse_Id(g.getId());
        List<Visite> visites = cpons.findByGrossesse_IdOrderByFaiteLeAscIdAsc(g.getId()).stream()
                .map(c -> new Visite(c.getFaiteLe(), c.getJoursApres(), c.getPoidsEnfant(), c.getTemperatureEnfant(),
                        c.getCordon() == null ? null : c.getCordon().name(), c.getIctere(), c.getVaccinsEnfantAJour(), c.getEtatEnfant())).toList();
        Vaccins vaccins = null;
        if (n.getPatient() != null) {
            try {
                var c = vaccination.carnet(n.getPatient().getId());
                vaccins = new Vaccins(c.faites(), c.enRetard(), c.completementVaccine(), c.prochainRendezVous());
            } catch (ResponseStatusException ignore) { /* Vaccination non accessible : la section reste vide. */ }
        }
        List<String> attention = new java.util.ArrayList<>();
        if (n.getPoids() != null && n.getPoids() < 2500) attention.add("Petit poids de naissance (" + n.getPoids() + " g) : surveiller la prise de poids et la température (méthode kangourou).");
        if (n.getPoids() != null && n.getPoids() >= 4000) attention.add("Macrosomie (" + n.getPoids() + " g) : surveiller la glycémie les premières heures.");
        if (n.getApgar5() != null && n.getApgar5() < 7) attention.add("Apgar à 5 minutes bas (" + n.getApgar5() + "/10) : suivi du développement recommandé.");
        if (a.getAgeGestationnel() < 259) attention.add("Né prématuré (" + AlertesMaternite.sa(a.getAgeGestationnel()) + ") : suivi rapproché.");
        if (Boolean.TRUE.equals(n.getProphylaxieArv())) attention.add("Enfant exposé au VIH : prophylaxie et dépistage précoce (PCR à 6 semaines).");
        if (n.getMalformation() != null) attention.add("Malformation notée : " + n.getMalformation());
        fiche.ifPresent(f -> {
            if (f.getRhesus() == FicheObstetricale.Rhesus.NEGATIF) attention.add("Mère rhésus négatif : vérifier le groupe de l'enfant (anti-D pour la mère si l'enfant est positif).");
            if (f.getSerologieVih() == FicheObstetricale.Vih.POSITIF && !Boolean.TRUE.equals(n.getProphylaxieArv())) attention.add("Mère VIH positive : vérifier la prophylaxie ARV de l'enfant.");
        });
        Patient enfant = n.getPatient();
        String cordon = fiche.map(f -> {
            StringBuilder b = new StringBuilder();
            if (f.getCordonLongueur() != null) b.append(f.getCordonLongueur()).append(" cm");
            if (f.getCordonInsertion() != null) b.append(b.isEmpty() ? "" : " · ").append("insertion ").append(f.getCordonInsertion().name().toLowerCase());
            if (f.getCordonAnomalies() != null) b.append(b.isEmpty() ? "" : " · ").append(f.getCordonAnomalies());
            return b.isEmpty() ? null : b.toString();
        }).orElse(null);
        return new DossierEnfant(n.getId(), enfant == null ? null : enfant.getId(),
                enfant == null ? "Enfant n° " + n.getRang() + " de " + FicheObstetricaleService.nomPatiente(mere) : FicheObstetricaleService.nomPatiente(enfant),
                enfant == null ? null : enfant.getNumeroDossier(), n.getRang(), n.getSexe().name(), n.getIssue().name(), a.getSurvenuLe(),
                a.getAgeGestationnel(), a.getMode().name(), a.getPresentation() == null ? null : a.getPresentation().name(),
                new Mesures(n.getPoids(), n.getTaille(), n.getPerimetreCranien(), n.getPerimetreThoracique(), n.getTemperature(), n.getApgar1(),
                        n.getApgar5(), n.getApgar10()),
                new Soins(n.isReanimation(), n.isAllaitementPrecoce(), n.isVitamineK(), n.getSechage(), n.getPeauAPeau(), n.getSoinsCordon(),
                        n.getSoinsYeux(), n.getBcg(), n.getPolio0(), n.getHepatiteB0(), n.getProphylaxieArv(), n.getRefere()),
                n.getBosseSeroSanguine(), n.getLesionsTraumatiques(), n.getMalformation(), n.getObservations(), mere.getId(),
                FicheObstetricaleService.nomPatiente(mere), mere.getNumeroDossier(), mere.getPhone(), g.getId(),
                fiche.map(FicheObstetricale::getNumero).orElse(null), a.getAccoucheur(), cordon, visites, vaccins, attention);
    }

    static Integer ageAnnees(LocalDate naissance) { return naissance == null ? null : Period.between(naissance, LocalDate.now()).getYears(); }
}
