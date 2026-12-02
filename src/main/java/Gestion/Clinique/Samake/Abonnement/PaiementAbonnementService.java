package Gestion.Clinique.Samake.Abonnement;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;
import org.springframework.web.server.ResponseStatusException;

import java.time.Duration;
import java.time.Instant;
import java.util.Locale;
import java.util.UUID;

/**
 * Paiements des factures d'abonnement.
 * <p>Un paiement Mobile Money se déroule en deux temps : l'initiation (le payeur reçoit une demande de validation
 * sur son téléphone), puis la confirmation, qui n'est acceptée que de l'opérateur (vérification serveur à serveur
 * ou notification signée). Le navigateur ne peut jamais déclarer lui-même un paiement réussi.
 * <p>L'appel à l'opérateur se fait hors transaction pour ne pas garder de verrou pendant l'échange réseau.
 */
@Service
public class PaiementAbonnementService {
    private static final Logger LOG = LoggerFactory.getLogger(PaiementAbonnementService.class);
    static final Duration DUREE_VALIDATION = Duration.ofMinutes(30);

    private final FactureAbonnementRepository factures;
    private final PaiementAbonnementRepository paiements;
    private final AbonnementService abonnements;
    private final PasserelleMobileMoney passerelle;
    private final NotificationAbonnement notifications;
    private final TransactionTemplate transaction;

    public PaiementAbonnementService(FactureAbonnementRepository factures, PaiementAbonnementRepository paiements,
                                     AbonnementService abonnements, PasserelleMobileMoney passerelle,
                                     NotificationAbonnement notifications, PlatformTransactionManager transactions) {
        this.factures = factures;
        this.paiements = paiements;
        this.abonnements = abonnements;
        this.passerelle = passerelle;
        this.notifications = notifications;
        this.transaction = new TransactionTemplate(transactions);
    }

    /** Lance un paiement Mobile Money : le payeur doit ensuite valider sur son téléphone. */
    public Vues.Paiement initierMobileMoney(long structureId, long factureId, PaiementAbonnement.Moyen operateur,
                                            String telephone, String auteur) {
        if (!passerelle.disponible())
            throw new ResponseStatusException(HttpStatus.SERVICE_UNAVAILABLE,
                "Le paiement Mobile Money n’est pas encore ouvert. Réglez par virement ou en espèces auprès de Keneyaso.");
        if (operateur == null || !operateur.mobileMoney())
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Choisissez Orange Money ou Moov Money.");
        String numero = normaliserTelephone(telephone);

        PaiementAbonnement paiement = transaction.execute(statut -> {
            FactureAbonnement facture = factures.verrouiller(factureId)
                .filter(f -> f.getStructureId() == structureId)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Facture introuvable."));
            if (!facture.ouverte()) throw AbonnementService.conflit("Cette facture n’est plus à régler.");
            if (facture.getMontantTtc() <= 0) throw AbonnementService.conflit("Cette facture n’a pas de montant à régler.");
            if (paiements.existsByFactureIdAndStatut(factureId, PaiementAbonnement.Statut.EN_ATTENTE))
                throw AbonnementService.conflit("Un paiement attend déjà la validation du payeur. Validez-le ou abandonnez-le.");
            PaiementAbonnement nouveau = new PaiementAbonnement();
            nouveau.setFacture(facture);
            nouveau.setStructureId(structureId);
            nouveau.setMontant(facture.getMontantTtc());
            nouveau.setDevise(facture.getDevise());
            nouveau.setMoyen(operateur);
            nouveau.setTelephone(numero);
            nouveau.setReferenceInterne("KNY" + UUID.randomUUID().toString().replace("-", "").substring(0, 20).toUpperCase(Locale.ROOT));
            nouveau.setInitieLe(Instant.now());
            nouveau.setEnregistrePar(auteur);
            return paiements.saveAndFlush(nouveau);
        });

        PasserelleMobileMoney.Reponse reponse;
        try {
            reponse = passerelle.initier(new PasserelleMobileMoney.Demande(paiement.getReferenceInterne(), paiement.getMontant(),
                paiement.getDevise(), numero, operateur, "Abonnement Keneyaso " + paiement.getFacture().getNumero()));
        } catch (RuntimeException erreur) {
            LOG.warn("Initiation Mobile Money impossible pour {}", paiement.getReferenceInterne(), erreur);
            reponse = new PasserelleMobileMoney.Reponse(PasserelleMobileMoney.Etat.ECHOUE, null, null,
                "L’opérateur n’a pas répondu. Aucun montant n’a été débité, réessayez.");
        }
        PasserelleMobileMoney.Reponse finale = reponse;
        return transaction.execute(statut -> {
            PaiementAbonnement courant = paiements.verrouiller(paiement.getId()).orElseThrow();
            if (finale.referenceOperateur() != null) courant.setReferenceOperateur(finale.referenceOperateur());
            courant.setMessage(finale.instructions() != null ? finale.instructions() : finale.message());
            if (finale.etat() == PasserelleMobileMoney.Etat.ECHOUE && courant.getStatut() == PaiementAbonnement.Statut.EN_ATTENTE) {
                courant.setStatut(PaiementAbonnement.Statut.ECHOUE);
                courant.setConfirmeLe(Instant.now());
            }
            return AbonnementService.vuePaiement(courant);
        });
    }

    /** État d'un paiement ; si l'opérateur est interrogeable, l'état est rafraîchi auprès de lui. */
    public Vues.Paiement suivre(long structureId, long paiementId) {
        PaiementAbonnement paiement = paiements.findByIdAndStructureId(paiementId, structureId)
            .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Paiement introuvable."));
        if (paiement.getStatut() == PaiementAbonnement.Statut.EN_ATTENTE && paiement.getMoyen().mobileMoney()
                && passerelle.disponible()) {
            rafraichir(paiement);
        }
        return transaction.execute(s -> AbonnementService.vuePaiement(paiements.findById(paiementId).orElseThrow()));
    }

    /** Le payeur renonce (code non reçu, mauvais numéro) : le paiement est clos, la facture reste à régler. */
    public Vues.Paiement abandonner(long structureId, long paiementId) {
        return transaction.execute(s -> {
            PaiementAbonnement paiement = paiements.verrouiller(paiementId)
                .filter(p -> p.getStructureId() == structureId)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Paiement introuvable."));
            if (paiement.getStatut() == PaiementAbonnement.Statut.EN_ATTENTE) {
                paiement.setStatut(PaiementAbonnement.Statut.ECHOUE);
                paiement.setMessage("Abandonné avant validation.");
                paiement.setConfirmeLe(Instant.now());
            }
            return AbonnementService.vuePaiement(paiement);
        });
    }

    /** Confirmation venant de l'opérateur (vérification ou notification signée). Idempotente. */
    public Vues.Paiement confirmer(long paiementId, String referenceOperateur, Long montantRecu, String source) {
        Vues.Paiement vue = transaction.execute(s -> {
            PaiementAbonnement paiement = paiements.verrouiller(paiementId).orElseThrow();
            if (paiement.getStatut() == PaiementAbonnement.Statut.REUSSI) return null;
            FactureAbonnement facture = factures.verrouiller(paiement.getFacture().getId()).orElseThrow();
            Instant maintenant = Instant.now();
            paiement.setStatut(PaiementAbonnement.Statut.REUSSI);
            paiement.setConfirmeLe(maintenant);
            if (referenceOperateur != null && !referenceOperateur.isBlank()) paiement.setReferenceOperateur(referenceOperateur);
            paiement.setMessage("Confirmé par " + source + ".");
            numeroterRecu(paiement);
            if (montantRecu != null && montantRecu != paiement.getMontant()) {
                paiement.setAnomalie("Montant reçu " + montantRecu + " différent du montant attendu " + paiement.getMontant()
                    + " : à régulariser par Keneyaso.");
            } else if (!facture.ouverte()) {
                paiement.setAnomalie("Facture " + facture.getNumero() + " déjà " + (facture.getStatut() == FactureAbonnement.Statut.PAYEE
                    ? "réglée" : "annulée") + " : paiement à rembourser ou à réaffecter par Keneyaso.");
            } else {
                paiement.setEffet(abonnements.appliquerFacturePayee(facture, maintenant));
            }
            if (paiement.getAnomalie() != null) LOG.warn("Paiement {} : {}", paiement.getReferenceInterne(), paiement.getAnomalie());
            return AbonnementService.vuePaiement(paiement);
        });
        if (vue == null) return transaction.execute(s -> AbonnementService.vuePaiement(paiements.findById(paiementId).orElseThrow()));
        notifications.paiementConfirme(paiementId);
        return vue;
    }

    public void echouer(long paiementId, String message) {
        transaction.executeWithoutResult(s -> {
            PaiementAbonnement paiement = paiements.verrouiller(paiementId).orElseThrow();
            if (paiement.getStatut() != PaiementAbonnement.Statut.EN_ATTENTE) return;
            paiement.setStatut(PaiementAbonnement.Statut.ECHOUE);
            paiement.setConfirmeLe(Instant.now());
            paiement.setMessage(message == null || message.isBlank() ? "Paiement refusé ou annulé par le payeur." : message);
        });
    }

    /** Règlement reçu hors ligne (espèces, virement, chèque, Mobile Money sur le compte marchand), saisi par la plateforme. */
    public Vues.Paiement enregistrerReglement(long factureId, PaiementAbonnement.Moyen moyen, Long montant, String reference,
                                              String auteur) {
        if (moyen == null) throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Moyen de paiement requis.");
        if (reference == null || reference.isBlank() || reference.length() > 120)
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Référence du règlement requise (120 caractères maximum).");
        long id = transaction.execute(s -> {
            FactureAbonnement facture = factures.verrouiller(factureId)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Facture introuvable."));
            if (!facture.ouverte()) throw AbonnementService.conflit("Cette facture n’est plus à régler.");
            if (montant == null || montant != facture.getMontantTtc())
                throw new ResponseStatusException(HttpStatus.BAD_REQUEST,
                    "Le montant doit être égal au total de la facture (" + facture.getMontantTtc() + " " + facture.getDevise() + ").");
            if (paiements.existsByFactureIdAndStatut(factureId, PaiementAbonnement.Statut.EN_ATTENTE))
                throw AbonnementService.conflit("Un paiement Mobile Money est en cours sur cette facture.");
            PaiementAbonnement paiement = new PaiementAbonnement();
            paiement.setFacture(facture);
            paiement.setStructureId(facture.getStructureId());
            paiement.setMontant(montant);
            paiement.setDevise(facture.getDevise());
            paiement.setMoyen(moyen);
            paiement.setReferenceInterne("KNY" + UUID.randomUUID().toString().replace("-", "").substring(0, 20).toUpperCase(Locale.ROOT));
            paiement.setReferenceOperateur(reference.trim());
            paiement.setInitieLe(Instant.now());
            paiement.setEnregistrePar(auteur);
            return paiements.saveAndFlush(paiement).getId();
        });
        return confirmer(id, reference.trim(), montant, "Keneyaso (" + auteur + ")");
    }

    /** Clôt les paiements restés sans réponse : dernier contrôle auprès de l'opérateur, sinon expiration. */
    public int clorePaiementsSansReponse() {
        int clos = 0;
        for (PaiementAbonnement paiement : paiements.findByStatutAndInitieLeBefore(PaiementAbonnement.Statut.EN_ATTENTE,
                Instant.now().minus(DUREE_VALIDATION))) {
            if (passerelle.disponible()) rafraichir(paiement);
            Boolean expire = transaction.execute(s -> {
                PaiementAbonnement courant = paiements.verrouiller(paiement.getId()).orElseThrow();
                if (courant.getStatut() != PaiementAbonnement.Statut.EN_ATTENTE) return false;
                courant.setStatut(PaiementAbonnement.Statut.EXPIRE);
                courant.setConfirmeLe(Instant.now());
                courant.setMessage("Aucune validation reçue dans les " + DUREE_VALIDATION.toMinutes() + " minutes.");
                return true;
            });
            if (Boolean.TRUE.equals(expire)) clos++;
        }
        return clos;
    }

    private void rafraichir(PaiementAbonnement paiement) {
        PasserelleMobileMoney.Reponse reponse;
        try {
            reponse = passerelle.verifier(paiement.getReferenceInterne(), paiement.getReferenceOperateur());
        } catch (RuntimeException erreur) {
            LOG.warn("Vérification Mobile Money impossible pour {}", paiement.getReferenceInterne(), erreur);
            return;
        }
        if (reponse.etat() == PasserelleMobileMoney.Etat.REUSSI)
            confirmer(paiement.getId(), reponse.referenceOperateur(), null, "l’opérateur " + paiement.getMoyen().name());
        else if (reponse.etat() == PasserelleMobileMoney.Etat.ECHOUE)
            echouer(paiement.getId(), reponse.message());
    }

    private void numeroterRecu(PaiementAbonnement paiement) {
        if (paiement.getRecuNumero() == null)
            paiement.setRecuNumero(String.format("RC-%d-%06d", java.time.LocalDate.now(ReglesAbonnement.BAMAKO).getYear(), paiement.getId()));
    }

    /** Numéro malien : 8 chiffres, avec ou sans indicatif +223 ; renvoyé au format +223XXXXXXXX. */
    static String normaliserTelephone(String telephone) {
        String chiffres = telephone == null ? "" : telephone.replaceAll("[\\s.\\-()]", "");
        if (chiffres.startsWith("00223")) chiffres = chiffres.substring(5);
        else if (chiffres.startsWith("+223")) chiffres = chiffres.substring(4);
        else if (chiffres.startsWith("223") && chiffres.length() == 11) chiffres = chiffres.substring(3);
        if (!chiffres.matches("[5-9]\\d{7}"))
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Numéro de téléphone malien attendu (8 chiffres).");
        return "+223" + chiffres;
    }
}
