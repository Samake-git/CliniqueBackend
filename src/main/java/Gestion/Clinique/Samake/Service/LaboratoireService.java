package Gestion.Clinique.Samake.Service;

import Gestion.Clinique.Samake.Model.*;
import Gestion.Clinique.Samake.Model.Analyse.Etape;
import Gestion.Clinique.Samake.Repository.*;
import Gestion.Clinique.Samake.SecurityConfig.Permission;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Slice;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.math.BigDecimal;
import java.util.Date;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Objects;
import java.util.stream.Collectors;

import static Gestion.Clinique.Samake.Model.ReferenceLaboratoire.Classement.*;

@Service
@Transactional(readOnly = true)
public class LaboratoireService {
    private final AnalyseRepository analyses;
    private final ConsultationRepository consultations;
    private final TypeAnalyseRepository types;
    private final ResultatExamenRepository resultats;
    private final UtilisateurRepository utilisateurs;
    private final RapportLaboratoireRepository rapports;
    private final SuiviCritiqueRepository suivis;

    public LaboratoireService(AnalyseRepository analyses, ConsultationRepository consultations,
                             TypeAnalyseRepository types, ResultatExamenRepository resultats,
                             UtilisateurRepository utilisateurs, RapportLaboratoireRepository rapports,
                             SuiviCritiqueRepository suivis) {
        this.analyses = analyses;
        this.consultations = consultations;
        this.types = types;
        this.resultats = resultats;
        this.utilisateurs = utilisateurs;
        this.rapports = rapports;
        this.suivis = suivis;
    }

    public Slice<Vue> lister(Integer consultation, Etape etape, int page) {
        if (page < 0 || page > 100_000) throw erreur(HttpStatus.BAD_REQUEST, "Page invalide.");
        var pagination = PageRequest.of(page, 30);
        Slice<Analyse> demandes;
        if (consultation != null) {
            demandes = analyses.findByConsultation_IdAndEtapeIsNotNullOrderByIdDesc(consultation, pagination);
        } else if (etape != null) {
            demandes = analyses.findByEtapeOrderByIdDesc(etape, pagination);
        } else {
            demandes = analyses.findByEtapeIsNotNullOrderByIdDesc(pagination);
        }
        return demandes.map(Vue::new);
    }

    public Vue consulter(int id) {
        return analyses.findById(id).filter(a -> a.getEtape() != null).map(Vue::new)
                .orElseThrow(() -> erreur(HttpStatus.NOT_FOUND, "Demande introuvable."));
    }

    @Transactional
    public Vue demander(int consultationId, int typeId, Utilisateur auteur) {
        if (!auteur.permissionsEffectives().contains(Permission.CONSULTATIONS_READ.code())) {
            throw erreur(HttpStatus.FORBIDDEN, "La consultation doit être accessible à votre compte.");
        }
        Consultation consultation = consultations.findById(consultationId)
                .orElseThrow(() -> erreur(HttpStatus.NOT_FOUND, "Consultation introuvable."));
        if (consultation.getTicket() == null) {
            throw erreur(HttpStatus.CONFLICT, "La consultation doit être reliée à un ticket.");
        }
        TypeAnalyse type = types.findById(typeId)
                .orElseThrow(() -> erreur(HttpStatus.NOT_FOUND, "Type d’analyse introuvable."));
        float prix = type.getPrix();
        long tarif = Math.round((double) prix);
        if (prix != tarif || tarif < 0 || tarif > 100_000_000) {
            throw erreur(HttpStatus.BAD_REQUEST, "Configurez un tarif entier en FCFA.");
        }
        Analyse analyse = new Analyse();
        analyse.setPatient(consultation.getPatient());
        analyse.setConsultation(consultation);
        analyse.setTypeAnalyse(type);
        analyse.setUser(utilisateurs.getReferenceById(auteur.getId()));
        analyse.setTarifVisite(tarif);
        analyse.setDateAnalyse(new Date());
        analyse.setEtat("En Attente");
        analyse.setEtape(Etape.DEMANDEE);
        return new Vue(analyses.save(analyse));
    }

    @Transactional
    public Vue prelever(int id, String code, String nature, Long auteurId) {
        Analyse analyse = verrouiller(id);
        attendre(analyse, Etape.DEMANDEE);
        analyse.setPreleveLe(Instant.now());
        analyse.setPrelevePar(auteurId);
        boolean suivi = code != null || nature != null;
        if (!suivi && analyse.getTypeAnalyse().getReferences().stream().anyMatch(r -> r.typeReference() != null)) {
            throw erreur(HttpStatus.BAD_REQUEST, "Les analyses structurées exigent un échantillon identifié.");
        }
        analyse.setCodeEchantillon(suivi ? texte(code, 60, "Indiquez le code de l’échantillon.") : null);
        analyse.setNatureEchantillon(suivi ? texte(nature, 120, "Indiquez la nature de l’échantillon.") : null);
        historiser(analyse, "PRELEVEMENT", auteurId, suivi ? analyse.getCodeEchantillon() + " · " + analyse.getNatureEchantillon() : null);
        analyse.setEtape(Etape.PRELEVEE);
        return new Vue(analyse);
    }

    @Transactional
    public Vue reception(int id, boolean accepte, String motif, Long auteurId) {
        Analyse analyse = verrouiller(id);
        attendre(analyse, Etape.PRELEVEE);
        if (analyse.getCodeEchantillon() == null || analyse.getRecuLe() != null || analyse.getSaisiLe() != null) {
            throw erreur(HttpStatus.CONFLICT, "Cette réception ne peut plus être enregistrée.");
        }
        if (accepte) {
            analyse.setRecuLe(Instant.now());
            analyse.setRecuPar(auteurId);
            historiser(analyse, "RECEPTION", auteurId, analyse.getCodeEchantillon());
        } else {
            historiser(analyse, "REFUS_ECHANTILLON", auteurId,
                    analyse.getCodeEchantillon() + " · " + texte(motif, 300, "Indiquez le motif du refus."));
            analyse.setCodeEchantillon(null);
            analyse.setNatureEchantillon(null);
            analyse.setPreleveLe(null);
            analyse.setPrelevePar(null);
            analyse.setEtape(Etape.DEMANDEE);
        }
        return new Vue(analyse);
    }

    @Transactional
    public Vue retourSaisie(int id, String motif, Instant saisieAttendue, Long auteurId) {
        Analyse analyse = verrouiller(id);
        attendre(analyse, Etape.A_VALIDER);
        verifierSaisie(analyse, saisieAttendue);
        historiser(analyse, "RETOUR_SAISIE", auteurId, texte(motif, 300, "Indiquez le motif du retour."));
        analyse.setEtape(Etape.PRELEVEE);
        return new Vue(analyse);
    }

    @Transactional
    public Vue saisir(int id, String valeur, List<MesureLaboratoire> mesures, Long auteurId) {
        Analyse analyse = verrouiller(id);
        attendre(analyse, Etape.PRELEVEE);
        if (analyse.getCodeEchantillon() != null && analyse.getRecuLe() == null) {
            throw erreur(HttpStatus.CONFLICT, "Enregistrez la réception de l’échantillon avant la saisie.");
        }
        List<ReferenceLaboratoire> catalogue = analyse.getTypeAnalyse().getReferences();
        List<MesureLaboratoire> lignes = verifierMesures(mesures, catalogue, analyse.getMesures());
        analyse.getMesures().clear();
        analyse.getMesures().addAll(lignes);
        if (lignes.isEmpty()) {
            analyse.setBrouillonResultat(texte(valeur, 2000, "Saisissez le résultat."));
        } else {
            analyse.setBrouillonResultat(null);
        }
        analyse.setSaisiLe(Instant.now().truncatedTo(ChronoUnit.MICROS));
        analyse.setSaisiPar(auteurId);
        historiser(analyse, "SAISIE", auteurId, null);
        analyse.setEtape(Etape.A_VALIDER);
        return new Vue(analyse);
    }

    public List<MesureLaboratoire> classer(int id, List<MesureLaboratoire> mesures, Integer revision) {
        Analyse analyse = analyses.findById(id).orElseThrow(() -> erreur(HttpStatus.NOT_FOUND, "Demande introuvable."));
        if (revision != null) {
            attendre(analyse, Etape.VALIDEE);
            if (!revision.equals(analyse.getVersionRapport())) {
                throw erreur(HttpStatus.CONFLICT, "Ouvrez la dernière version publiée avant de la rectifier.");
            }
            return mesuresRectifiees(analyse, rapport(id, revision), mesures);
        }
        attendre(analyse, Etape.PRELEVEE);
        return verifierMesures(mesures, analyse.getTypeAnalyse().getReferences(), analyse.getMesures());
    }

    @Transactional
    public Vue valider(int id, Instant saisieAttendue, String communication, String conclusion, Utilisateur auteur) {
        Analyse analyse = verrouiller(id);
        attendre(analyse, Etape.A_VALIDER);
        verifierSaisie(analyse, saisieAttendue);
        return produireRapport(analyse, auteur, 1, analyse.getTypeAnalyse().getNom(), null, communication, conclusion);
    }

    @Transactional
    public Vue rectifier(int id, int revision, List<MesureLaboratoire> mesures, String valeur, String motif,
                         String communication, String conclusion, Utilisateur auteur) {
        Analyse analyse = verrouiller(id);
        attendre(analyse, Etape.VALIDEE);
        if (analyse.getVersionRapport() == null || analyse.getVersionRapport() != revision) {
            throw erreur(HttpStatus.CONFLICT, "Ouvrez la dernière version publiée avant de la rectifier.");
        }
        RapportLaboratoire precedent = rapport(id, revision);
        String motifValide = texte(motif, 300, "Indiquez le motif du rectificatif.");
        List<MesureLaboratoire> lignes = mesuresRectifiees(analyse, precedent, mesures);
        analyse.getMesures().clear();
        analyse.getMesures().addAll(lignes);
        analyse.setBrouillonResultat(lignes.isEmpty() ? texte(valeur, 2000, "Saisissez le résultat.") : null);
        return produireRapport(analyse, auteur, revision + 1, precedent.getExamen(), motifValide, communication, conclusion);
    }

    private List<MesureLaboratoire> mesuresRectifiees(Analyse analyse, RapportLaboratoire precedent, List<MesureLaboratoire> mesures) {
        var nomsPublies = precedent.getMesures().stream().map(m -> cle(m.reference().parametre())).collect(Collectors.toSet());
        List<ReferenceLaboratoire> catalogue = analyse.getTypeAnalyse().getReferences().stream()
                .filter(reference -> nomsPublies.contains(cle(reference.parametre()))).toList();
        List<MesureLaboratoire> lignes = verifierMesures(mesures, catalogue, precedent.getMesures());
        if (!lignes.stream().map(m -> cle(m.reference().parametre())).collect(Collectors.toSet()).equals(nomsPublies)) {
            throw erreur(HttpStatus.BAD_REQUEST, "Conservez les paramètres du compte rendu à rectifier.");
        }
        return lignes;
    }

    public RapportLaboratoire rapport(int id, int revision) {
        RapportLaboratoire rapport = rapports.findByAnalyseIdAndRevision(id, revision)
                .orElseThrow(() -> erreur(HttpStatus.NOT_FOUND, "Compte rendu introuvable."));
        // Initialise la collection dans la transaction de lecture, y compris si Open Session in View est désactivé.
        org.hibernate.Hibernate.initialize(rapport.getMesures());
        return rapport;
    }

    private Vue produireRapport(Analyse analyse, Utilisateur auteur, int revision, String examen,
                                String motif, String communication, String conclusion) {
        boolean critique = analyse.getMesures().stream().anyMatch(mesure -> {
            var classement = mesure.classement();
            return classement == CRITIQUE_BAS || classement == CRITIQUE_HAUT;
        });
        String communicationValidee = critique
                ? texte(communication, 500, "Documentez le contact ou la tentative de contact pour le résultat critique.")
                : texteFacultatif(communication, 500);
        Instant publication = Instant.now();
        rapports.save(new RapportLaboratoire(analyse, revision, auteur, publication, examen, motif, communicationValidee,
                texteFacultatif(conclusion, 2000)));
        if (critique) suivis.save(new SuiviCritique(analyse.getId(), revision, publication));
        analyse.setVersionRapport(revision);
        Utilisateur validateur = utilisateurs.getReferenceById(auteur.getId());
        if (analyse.getMesures().isEmpty()) publier(analyse, validateur, Date.from(publication), examen, null);
        else analyse.getMesures().forEach(mesure -> publier(analyse, validateur, Date.from(publication), examen, mesure));
        analyse.setEtape(Etape.VALIDEE);
        analyse.setEtat("Traiter");
        analyse.setTermineLe(publication);
        analyse.setTerminePar(auteur.getId());
        historiser(analyse, revision == 1 ? "PUBLICATION" : "RECTIFICATIF", auteur.getId(), motif);
        return new Vue(analyse);
    }

    public long suivisEnAttente() {
        return suivis.compterEnAttente();
    }

    public Slice<Alerte> alertes(boolean historique, int page) {
        if (page < 0 || page > 100_000) throw erreur(HttpStatus.BAD_REQUEST, "Page invalide.");
        return suivis.file(historique, PageRequest.of(page, 20)).map(suivi -> {
            Analyse analyse = analyses.findById(suivi.getAnalyseId())
                    .orElseThrow(() -> erreur(HttpStatus.NOT_FOUND, "Demande introuvable."));
            return alerte(suivi, analyse);
        });
    }

    @Transactional
    public Alerte contact(long id, NouvelleTentative demande, Long auteurId) {
        Analyse analyse = analyses.verrouillerPourSuivi(id)
                .orElseThrow(() -> erreur(HttpStatus.NOT_FOUND, "Suivi introuvable."));
        SuiviCritique suivi = suivis.findById(id).orElseThrow(() -> erreur(HttpStatus.NOT_FOUND, "Suivi introuvable."));
        String reference = texte(demande.reference(), 36, "Référence de saisie manquante.");
        try {
            if (!java.util.UUID.fromString(reference).toString().equals(reference)) throw new IllegalArgumentException();
        } catch (IllegalArgumentException exception) {
            throw erreur(HttpStatus.BAD_REQUEST, "Référence de saisie invalide.");
        }
        String destinataire = texte(demande.destinataire(), 120, "Indiquez le destinataire.");
        String note = texteFacultatif(demande.note(), 500);
        if (demande.canal() == null || demande.issue() == null) {
            throw erreur(HttpStatus.BAD_REQUEST, "Indiquez le canal et l’issue du contact.");
        }
        var precedent = suivi.getContacts().stream().filter(c -> c.getReference().equals(reference)).findFirst();
        if (precedent.isPresent()) {
            var contact = precedent.get();
            if (!Objects.equals(contact.getAuteurId(), auteurId) || !contact.getDestinataire().equals(destinataire)
                    || contact.getCanal() != demande.canal() || contact.getIssue() != demande.issue() || !Objects.equals(contact.getNote(), note)) {
                throw erreur(HttpStatus.CONFLICT, "Cette référence correspond à une autre tentative.");
            }
            return alerte(suivi, analyse);
        }
        if (!Objects.equals(analyse.getVersionRapport(), suivi.getRevision()) || suivi.getConfirmeLe() != null) {
            throw erreur(HttpStatus.CONFLICT, "Ce suivi est déjà clôturé ou concerne une version remplacée.");
        }
        suivi.ajouter(new SuiviCritique.Contact(reference, Instant.now(), auteurId, destinataire, demande.canal(), demande.issue(), note));
        return alerte(suivi, analyse);
    }

    private Alerte alerte(SuiviCritique suivi, Analyse analyse) {
        RapportLaboratoire document = rapport(suivi.getAnalyseId(), suivi.getRevision());
        return new Alerte(suivi.getId(), suivi.getAnalyseId(), suivi.getRevision(), document.getPatient(), document.getExamen(),
                suivi.getOuvertLe(), suivi.getConfirmeLe(), Objects.equals(analyse.getVersionRapport(), suivi.getRevision()),
                document.getCommunicationCritique(), List.copyOf(suivi.getContacts()));
    }

    public record NouvelleTentative(String reference, String destinataire, SuiviCritique.Canal canal,
                                    SuiviCritique.Issue issue, String note) {}
    public record Alerte(Long id, int analyseId, int revision, String patient, String examen, Instant ouvertLe,
                        Instant confirmeLe, boolean versionActive, String notePublication, List<SuiviCritique.Contact> contacts) {}

    public List<ReferenceLaboratoire> references(int typeId) {
        return types.findById(typeId).map(type -> List.copyOf(type.getReferences()))
                .orElseThrow(() -> erreur(HttpStatus.NOT_FOUND, "Type d’analyse introuvable."));
    }

    @Transactional
    public List<ReferenceLaboratoire> enregistrerReferences(int typeId, List<ReferenceLaboratoire> references) {
        verifierTaille(references);
        List<ReferenceLaboratoire> valides = references.stream().map(this::referenceValidee).toList();
        verifierDoublons(valides);
        TypeAnalyse type = types.findForUpdateById(typeId)
                .orElseThrow(() -> erreur(HttpStatus.NOT_FOUND, "Type d’analyse introuvable."));
        type.getReferences().clear();
        type.getReferences().addAll(valides);
        return valides;
    }

    public List<ReferenceLaboratoire> apercuImport(int typeId, List<ImportReferencesLaboratoire.Ligne> lignes) {
        if (!types.existsById(typeId)) throw erreur(HttpStatus.NOT_FOUND, "Type d’analyse introuvable.");
        List<ReferenceLaboratoire> valides = lignes.stream().map(ligne -> {
            try {
                return referenceValidee(ligne.reference());
            } catch (ResponseStatusException exception) {
                throw erreur(HttpStatus.BAD_REQUEST, "Ligne " + ligne.numero() + " · " + exception.getReason());
            }
        }).toList();
        verifierDoublons(valides);
        return valides;
    }

    private void verifierDoublons(List<ReferenceLaboratoire> references) {
        var cles = new HashSet<List<String>>();
        for (var reference : references) {
            if (!cles.add(List.of(cle(reference.parametre()), cle(Objects.toString(reference.contexte(), ""))))) {
                throw erreur(HttpStatus.BAD_REQUEST, "Deux références possèdent le même paramètre et le même contexte.");
            }
        }
    }

    private void publier(Analyse analyse, Utilisateur validateur, Date date, String examen, MesureLaboratoire mesure) {
        ResultatExamen resultat = new ResultatExamen();
        resultat.setAnalyse(analyse);
        resultat.setNomExamen(examen);
        resultat.setVersionRapport(analyse.getVersionRapport());
        resultat.setUser(validateur);
        resultat.setDateExamen(date);
        if (mesure == null) {
            resultat.setResultat(analyse.getBrouillonResultat());
        } else {
            ReferenceLaboratoire reference = mesure.reference();
            resultat.setNomExamen(resultat.getNomExamen() + " · " + reference.parametre());
            resultat.setResultat(mesure.valeur());
            resultat.setUnite(reference.unite());
            resultat.setNorme(reference.libelle());
            resultat.setContexteReference(reference.contexte());
            resultat.setCommentaire(mesure.commentaire());
            resultat.setClassement(mesure.classement());
        }
        resultats.save(resultat);
    }

    private List<MesureLaboratoire> verifierMesures(List<MesureLaboratoire> mesures, List<ReferenceLaboratoire> catalogue,
                                                    List<MesureLaboratoire> precedentes) {
        List<MesureLaboratoire> entrees = mesures == null ? List.of() : mesures;
        verifierTaille(entrees);
        var referencesPrecedentes = precedentes.stream().map(MesureLaboratoire::reference).toList();
        var valides = entrees.stream().map(mesure -> {
            if (mesure == null) throw erreur(HttpStatus.BAD_REQUEST, "Renseignez chaque paramètre.");
            var reference = referenceValidee(mesure.reference());
            boolean reglee = java.util.stream.Stream.concat(catalogue.stream(), referencesPrecedentes.stream())
                    .anyMatch(r -> r.typeReference() != null && cle(r.parametre()).equals(cle(reference.parametre())));
            if ((reglee || reference.typeReference() != null)
                    && !catalogue.contains(reference) && !referencesPrecedentes.contains(reference)) {
                throw erreur(HttpStatus.BAD_REQUEST, "Sélectionnez une référence du catalogue pour " + reference.parametre() + ".");
            }
            if (reglee && reference.typeReference() == null) {
                throw erreur(HttpStatus.BAD_REQUEST, "Une référence structurée est requise pour " + reference.parametre() + ".");
            }
            String valeur = texte(mesure.valeur(), 2000, "Saisissez une valeur pour chaque paramètre.");
            String commentaire = texteFacultatif(mesure.commentaire(), 255);
            var classement = reference.classer(valeur);
            if (classement == A_VERIFIER && commentaire == null) {
                throw erreur(HttpStatus.BAD_REQUEST, "Documentez la valeur non numérique pour " + reference.parametre() + ".");
            }
            return new MesureLaboratoire(reference, valeur, commentaire, classement);
        }).toList();
        var parametres = valides.stream().map(m -> cle(m.reference().parametre())).collect(Collectors.toSet());
        if (parametres.size() != valides.size()) {
            throw erreur(HttpStatus.BAD_REQUEST, "Saisissez un résultat et une seule référence applicable par paramètre.");
        }
        if (catalogue.stream().anyMatch(r -> r.typeReference() != null && !parametres.contains(cle(r.parametre())))) {
            throw erreur(HttpStatus.BAD_REQUEST, "Renseignez tous les paramètres structurés du catalogue.");
        }
        return valides;
    }

    private void verifierTaille(List<?> lignes) {
        if (lignes == null || lignes.size() > 50) {
            throw erreur(HttpStatus.BAD_REQUEST, "Renseignez au maximum 50 lignes.");
        }
    }

    private ReferenceLaboratoire referenceValidee(ReferenceLaboratoire reference) {
        if (reference == null) throw erreur(HttpStatus.BAD_REQUEST, "Renseignez chaque paramètre.");
        String nom = texte(reference.parametre(), 100, "Indiquez le nom du paramètre.");
        String unite = texteFacultatif(reference.unite(), 30);
        String contexte = texteFacultatif(reference.contexte(), 120);
        var type = reference.typeReference();
        if (type == null) return new ReferenceLaboratoire(nom, unite, texteFacultatif(reference.norme(), 255),
                contexte, null, null, null, null, null, null, null);
        String source = texte(reference.source(), 180, "Indiquez la source ou la version de la procédure de référence.");
        if (type == ReferenceLaboratoire.TypeReference.QUALITATIVE) {
            return new ReferenceLaboratoire(nom, unite, null, contexte, type, null, null, null, null,
                    texte(reference.attendu(), 120, "Indiquez la réponse qualitative attendue."), source);
        }
        BigDecimal bas = borne(reference.borneBasse());
        BigDecimal haut = borne(reference.borneHaute());
        BigDecimal critiqueBas = borne(reference.critiqueBasse());
        BigDecimal critiqueHaut = borne(reference.critiqueHaute());
        if ((bas == null && haut == null) || (bas != null && haut != null && bas.compareTo(haut) > 0)
                || (critiqueBas != null && (bas == null || critiqueBas.compareTo(bas) >= 0))
                || (critiqueHaut != null && (haut == null || critiqueHaut.compareTo(haut) <= 0))) {
            throw erreur(HttpStatus.BAD_REQUEST, "Vérifiez l’ordre des bornes et placez les seuils critiques hors de l’intervalle.");
        }
        return new ReferenceLaboratoire(nom, unite, null, contexte, type, format(bas), format(haut),
                format(critiqueBas), format(critiqueHaut), null, source);
    }

    private BigDecimal borne(String entree) {
        if (entree == null || entree.isBlank()) return null;
        BigDecimal valeur = ReferenceLaboratoire.decimal(entree.strip());
        if (valeur == null) throw erreur(HttpStatus.BAD_REQUEST, "Les bornes doivent être des nombres décimaux.");
        return valeur;
    }

    private String format(BigDecimal valeur) {
        return valeur == null ? null : valeur.stripTrailingZeros().toPlainString();
    }

    private String cle(String valeur) {
        return valeur.strip().toLowerCase(Locale.ROOT);
    }

    private String texteFacultatif(String valeur, int limite) {
        return valeur == null || valeur.isBlank() ? null : texte(valeur, limite, "Un champ dépasse la longueur autorisée.");
    }

    @Transactional
    public Vue annuler(int id, String motif, Long auteurId) {
        Analyse analyse = verrouiller(id);
        if (analyse.getEtape() == Etape.VALIDEE || analyse.getEtape() == Etape.ANNULEE) {
            throw erreur(HttpStatus.CONFLICT, "Cette demande est déjà terminée.");
        }
        analyse.setMotifAnnulation(texte(motif, 300, "Indiquez le motif d’annulation."));
        analyse.setEtape(Etape.ANNULEE);
        analyse.setEtat("Annulée");
        terminer(analyse, auteurId);
        return new Vue(analyse);
    }

    private Analyse verrouiller(int id) {
        return analyses.findForUpdateById(id).filter(a -> a.getEtape() != null)
                .orElseThrow(() -> erreur(HttpStatus.NOT_FOUND, "Demande introuvable."));
    }

    private void attendre(Analyse analyse, Etape etape) {
        if (analyse.getEtape() != etape) {
            throw erreur(HttpStatus.CONFLICT, "Actualisez la demande. Son état ne permet pas cette action.");
        }
    }

    private void verifierSaisie(Analyse analyse, Instant saisieAttendue) {
        if (saisieAttendue == null && analyse.getMesures().stream().anyMatch(m -> m.reference().typeReference() != null)) {
            throw erreur(HttpStatus.BAD_REQUEST, "Confirmez la version de la saisie examinée.");
        }
        if (saisieAttendue != null && !saisieAttendue.equals(analyse.getSaisiLe())) {
            throw erreur(HttpStatus.CONFLICT, "La saisie a changé depuis l’ouverture du résultat.");
        }
    }

    private void historiser(Analyse analyse, String action, Long auteur, String detail) {
        analyse.getJournal().add(new EvenementLaboratoire(action, Instant.now(), auteur, detail));
    }

    private void terminer(Analyse analyse, Long auteurId) {
        analyse.setTermineLe(Instant.now());
        analyse.setTerminePar(auteurId);
    }

    private String texte(String valeur, int limite, String message) {
        if (valeur == null || valeur.isBlank() || valeur.strip().length() > limite) {
            throw erreur(HttpStatus.BAD_REQUEST, message);
        }
        return valeur.strip();
    }

    private ResponseStatusException erreur(HttpStatus statut, String message) {
        return new ResponseStatusException(statut, message);
    }

    public record Vue(int id, int consultationId, Long ticketId, String patient, String examen, int typeId, Etape etape,
                      Long tarif, Instant preleveLe, Long prelevePar, Instant saisiLe, Long saisiPar,
                      String resultat, List<MesureLaboratoire> mesures, Instant termineLe, Long terminePar,
                      String motifAnnulation, String codeEchantillon, String natureEchantillon, Instant recuLe,
                      Integer versionRapport, List<EvenementLaboratoire> journal) {
        Vue(Analyse analyse) {
            this(analyse.getId(), analyse.getConsultation().getId(), analyse.getConsultation().getTicket().getId(),
                    analyse.getPatient().getPrenom() + " " + analyse.getPatient().getNom(),
                    analyse.getTypeAnalyse().getNom(), analyse.getTypeAnalyse().getId(), analyse.getEtape(), analyse.getTarifVisite(),
                    analyse.getPreleveLe(), analyse.getPrelevePar(), analyse.getSaisiLe(), analyse.getSaisiPar(),
                    analyse.getBrouillonResultat(), List.copyOf(analyse.getMesures()), analyse.getTermineLe(),
                    analyse.getTerminePar(), analyse.getMotifAnnulation(), analyse.getCodeEchantillon(),
                    analyse.getNatureEchantillon(), analyse.getRecuLe(), analyse.getVersionRapport(), List.copyOf(analyse.getJournal()));
        }
    }
}
