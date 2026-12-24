package Gestion.Clinique.Samake.Service;

import Gestion.Clinique.Samake.Assurance.PriseEnCharge;
import Gestion.Clinique.Samake.Assurance.PriseEnCharge.Source;
import Gestion.Clinique.Samake.Assurance.TiersPayant;
import Gestion.Clinique.Samake.Model.Facture;
import Gestion.Clinique.Samake.Model.Analyse;
import Gestion.Clinique.Samake.Model.Facture.Ligne;
import Gestion.Clinique.Samake.Model.ReglementFacture;
import Gestion.Clinique.Samake.Model.ReglementFacture.Mode;
import Gestion.Clinique.Samake.Model.Ticket;
import Gestion.Clinique.Samake.Repository.FactureRepository;
import Gestion.Clinique.Samake.Repository.AnalyseRepository;
import Gestion.Clinique.Samake.Repository.ReglementFactureRepository;
import Gestion.Clinique.Samake.Repository.TicketRepository;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Slice;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

import java.time.Instant;
import java.math.BigDecimal;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.UUID;
import java.util.stream.Collectors;

@Service
@Transactional(readOnly = true)
public class FacturationService {
    /** Analyses à facturer : toutes sauf les annulées. */
    private static final List<Analyse.Etape> A_FACTURER = List.of(Analyse.Etape.DEMANDEE, Analyse.Etape.PRELEVEE,
            Analyse.Etape.A_VALIDER, Analyse.Etape.VALIDEE);
    private final TicketRepository tickets;
    private final FactureRepository factures;
    private final ReglementFactureRepository reglements;
    private final AnalyseRepository analyses;
    private final TiersPayant tiersPayant;

    public FacturationService(TicketRepository tickets, FactureRepository factures, ReglementFactureRepository reglements,
                              AnalyseRepository analyses, TiersPayant tiersPayant) {
        this.tiersPayant = tiersPayant;
        this.tickets = tickets;
        this.factures = factures;
        this.reglements = reglements;
        this.analyses = analyses;
    }

    public Slice<Visite> rechercher(String recherche, int page) {
        if (page < 0 || page > 100_000) {
            throw erreur(HttpStatus.BAD_REQUEST, "Page invalide.");
        }
        String terme = recherche.strip().toLowerCase(Locale.ROOT);
        if (terme.length() > 100) throw erreur(HttpStatus.BAD_REQUEST, "Recherche trop longue.");
        if (terme.isEmpty()) return tickets.dernieresVisites(PageRequest.of(page, 30)).map(Visite::new);
        long numero;
        try {
            numero = Long.parseLong(terme);
        } catch (NumberFormatException e) {
            numero = 0;
        }
        return tickets.rechercherPourCaisse(terme, numero, PageRequest.of(page, 30)).map(Visite::new);
    }

    public Dossier consulter(Long ticketId) {
        Ticket ticket = tickets.findById(ticketId).orElseThrow(() -> erreur(HttpStatus.NOT_FOUND, "Ticket introuvable."));
        verifierPatient(ticket);
        return new Dossier(new Visite(ticket), factures.findByTicket_Id(ticketId).map(this::vue).orElse(null));
    }

    @Transactional
    public VueFacture ouvrir(Long ticketId) {
        Ticket ticket = verrouillerTicket(ticketId);
        return factures.findByTicket_Id(ticketId).map(this::vue).orElseGet(() -> {
            if (ticket.isEstPaye()) throw erreur(HttpStatus.CONFLICT, "Ce ticket a déjà été encaissé.");
            float prix = ticket.getMotifConsultation().getPrix();
            long montant = Math.round((double) prix);
            if (prix != montant || montant < 0 || montant > 100_000_000) {
                throw erreur(HttpStatus.BAD_REQUEST, "Le tarif du motif doit être un montant entier en FCFA.");
            }
            Facture facture = new Facture(ticket, ticket.getMotifConsultation().getNom(), montant);
            // Les analyses déjà prescrites pour la visite s'ajoutent d'elles-mêmes : rien à ressaisir à la caisse.
            for (Analyse analyse : analysesDeLaVisite(ticketId)) facture.getLignes().add(ligneAnalyse(analyse));
            return vue(factures.save(facture));
        });
    }

    @Transactional
    public VueFacture ajouterLigne(Long ticketId, DemandeLigne demande) {
        Facture facture = facturePourModification(ticketId);
        verifierModificationLignes(facture);
        if (facture.getLignes().size() >= 100) {
            throw erreur(HttpStatus.BAD_REQUEST, "Cette facture contient déjà 100 lignes.");
        }
        if (demande.analyseId() != null) {
            throw erreur(HttpStatus.BAD_REQUEST, "Ajoutez les analyses depuis les demandes de la visite.");
        }
        facture.getLignes().add(ligne(demande));
        return vue(facture);
    }

    public List<Ligne> analysesFacturables(Long ticketId) {
        Ticket ticket = tickets.findById(ticketId).orElseThrow(() -> erreur(HttpStatus.NOT_FOUND, "Ticket introuvable."));
        verifierPatient(ticket);
        java.util.Set<Integer> facturees = factures.findByTicket_Id(ticketId).map(Facture::getLignes).orElse(List.of()).stream()
                .map(Ligne::analyseId).filter(java.util.Objects::nonNull).collect(java.util.stream.Collectors.toSet());
        return analysesDeLaVisite(ticketId).stream().filter(a -> !facturees.contains(a.getId())).map(this::ligneAnalyse).toList();
    }

    /**
     * Analyses de la visite à facturer : toutes celles qui ne sont pas annulées, dès leur prescription. Le laboratoire
     * ne prélève (hors urgence) qu'une analyse réglée : la caisse doit donc pouvoir l'encaisser avant le prélèvement.
     */
    private List<Analyse> analysesDeLaVisite(Long ticketId) {
        return analyses.findByConsultation_Ticket_IdAndEtapeInOrderByIdAsc(ticketId, A_FACTURER);
    }

    /**
     * Une analyse annulée sort de la facture tant que rien n'a été encaissé ; après un encaissement la ligne reste
     * (le remboursement se décide à la caisse) et la facture n'est pas modifiée en silence.
     */
    @Transactional
    public void retirerAnalyseAnnulee(Long ticketId, int analyseId) {
        factures.findByTicket_Id(ticketId).ifPresent(facture -> {
            if (!reglements.findByFacture_IdOrderByIdAsc(facture.getId()).isEmpty()) return;
            if (facture.getLignes().removeIf(ligne -> Integer.valueOf(analyseId).equals(ligne.analyseId()))) {
                synchroniserTicket(ticketId, facture);
            }
        });
    }

    /**
     * Analyse prescrite alors que la facture de la visite existe déjà : elle y entre d'office, même après le paiement
     * de la consultation. Une facture déjà portée sur un bordereau de tiers payant n'est pas touchée (la caisse
     * l'ajoute alors à la main).
     */
    @Transactional
    public void facturerAnalysePrescrite(Long ticketId, int analyseId) {
        if (factures.findByTicket_Id(ticketId).isEmpty()) return;
        try {
            tiersPayant.verifierModifiable(Source.FACTURE, ticketId);
        } catch (ResponseStatusException figee) {
            return;
        }
        ajouterAnalyse(ticketId, analyseId);
    }

    @Transactional
    public VueFacture ajouterAnalyse(Long ticketId, int analyseId) {
        Facture facture = facturePourModification(ticketId);
        // Contrairement aux autres actes, une analyse prescrite s'ajoute même après un premier encaissement : le patient
        // règle souvent la consultation d'abord, puis revient payer ses analyses avant le prélèvement.
        // Seule une facture déjà portée sur un bordereau de tiers payant reste figée.
        tiersPayant.verifierModifiable(Source.FACTURE, facture.getTicket().getId());
        if (facture.getLignes().stream().anyMatch(ligne -> Integer.valueOf(analyseId).equals(ligne.analyseId()))) {
            return vue(facture);
        }
        if (facture.getLignes().size() >= 100) throw erreur(HttpStatus.BAD_REQUEST, "Cette facture contient déjà 100 lignes.");
        Analyse analyse = analyses.findForUpdateById(analyseId)
                .filter(a -> a.getEtape() != null && a.getEtape() != Analyse.Etape.ANNULEE)
                .filter(a -> ticketId.equals(a.getConsultation().getTicket().getId()))
                .orElseThrow(() -> erreur(HttpStatus.NOT_FOUND, "Analyse introuvable sur cette visite."));
        facture.getLignes().add(ligneAnalyse(analyse));
        synchroniserTicket(ticketId, facture);
        return vue(facture);
    }

    @Transactional
    public VueFacture supprimerLigne(Long ticketId, int position, DemandeLigne attendue) {
        Facture facture = facturePourModification(ticketId);
        verifierModificationLignes(facture);
        if (position < 1 || position >= facture.getLignes().size()
                || !facture.getLignes().get(position).equals(ligne(attendue))) {
            throw erreur(HttpStatus.CONFLICT, "La ligne a changé. Rechargez la facture.");
        }
        facture.getLignes().remove(position);
        return vue(facture);
    }

    @Transactional
    public VueFacture encaisser(Long ticketId, Encaissement demande, Long caissier) {
        Facture facture = facturePourModification(ticketId);
        long montant = entier(demande.montant(), 1, 10_000_000_000_000L);
        if (demande.reference() == null || demande.mode() == null) {
            throw erreur(HttpStatus.BAD_REQUEST, "Indiquez un montant et un mode de règlement.");
        }
        String reference = demande.reference().toString();
        String externe = demande.referenceExterne() == null ? null : demande.referenceExterne().strip();
        if (externe != null && externe.isEmpty()) externe = null;
        if (externe != null && externe.length() > 80) throw erreur(HttpStatus.BAD_REQUEST, "Référence de transaction trop longue.");
        if (externe == null && (demande.mode() == Mode.MOBILE_MONEY || demande.mode() == Mode.VIREMENT)) {
            throw erreur(HttpStatus.BAD_REQUEST, "Indiquez la référence de la transaction (SMS de l’opérateur ou avis de virement).");
        }
        var historique = reglements.findByFacture_IdOrderByIdAsc(facture.getId());
        var precedent = historique.stream().filter(p -> reference.equals(p.getReferenceSaisie())).findFirst();
        if (precedent.isPresent()) {
            ReglementFacture reglement = precedent.get();
            if (reglement.getMontant() != montant || reglement.getMode() != demande.mode()) {
                throw erreur(HttpStatus.CONFLICT, "Cette référence a déjà servi pour un autre règlement.");
            }
            return vue(facture);
        }
        if (montant > total(facture) - part(facture) - encaisse(historique)) {
            throw erreur(HttpStatus.CONFLICT, "Le montant dépasse le reste à payer par le patient.");
        }
        reglements.save(new ReglementFacture(facture, reference, montant, demande.mode(), caissier, externe));
        synchroniserTicket(ticketId, facture);
        return vue(facture);
    }

    @Transactional
    public VueFacture annuler(Long ticketId, Long reglementId, Annulation demande, Long caissier) {
        Facture facture = facturePourModification(ticketId);
        if (demande.motif() == null || demande.motif().isBlank() || demande.motif().strip().length() > 300) {
            throw erreur(HttpStatus.BAD_REQUEST, "Indiquez le motif de l’annulation.");
        }
        ReglementFacture reglement = reglements.findByFacture_IdOrderByIdAsc(facture.getId()).stream()
                .filter(p -> reglementId.equals(p.getId())).findFirst()
                .orElseThrow(() -> erreur(HttpStatus.NOT_FOUND, "Règlement introuvable."));
        if (reglement.getAnnuleLe() == null) reglement.annuler(caissier, demande.motif().strip());
        synchroniserTicket(ticketId, facture);
        return vue(facture);
    }

    /**
     * Ce que le patient doit pour une visite, facture ouverte ou non : sans facture, le tarif du motif et les analyses
     * prescrites (ce que la caisse facturera d'office à l'ouverture). Toutes les visites sont lues ensemble : la file
     * de la caisse reste rapide même avec des centaines d'impayés.
     */
    public Map<Long, DuVisite> dus(List<Ticket> visites) {
        if (visites.isEmpty()) return Map.of();
        List<Long> ids = visites.stream().map(Ticket::getId).toList();
        Map<Long, Facture> ouvertes = factures.findByTicket_IdIn(ids).stream().collect(Collectors.toMap(f -> f.getTicket().getId(), f -> f));
        Map<Long, List<ReglementFacture>> paiements = ouvertes.isEmpty() ? Map.of()
                : reglements.findByFacture_IdInOrderByIdAsc(ouvertes.values().stream().map(Facture::getId).toList()).stream()
                .collect(Collectors.groupingBy(r -> r.getFacture().getId()));
        List<Long> sansFacture = ids.stream().filter(id -> !ouvertes.containsKey(id)).toList();
        Map<Long, List<Analyse>> prescrites = sansFacture.isEmpty() ? Map.of() : analyses.desVisites(sansFacture, A_FACTURER).stream()
                .collect(Collectors.groupingBy(a -> a.getConsultation().getTicket().getId()));
        Map<Long, PriseEnCharge> prises = tiersPayant.parDocument(Source.FACTURE, ids);
        Map<Long, DuVisite> dus = new HashMap<>();
        for (Ticket ticket : visites) {
            Long id = ticket.getId();
            Facture facture = ouvertes.get(id);
            List<Ligne> lignes = facture != null ? List.copyOf(facture.getLignes()) : lignesPrevues(ticket, prescrites.getOrDefault(id, List.of()));
            long total = lignes.stream().mapToLong(Ligne::montant).sum();
            long part = prises.containsKey(id) ? prises.get(id).partPour(total) : 0;
            long encaisse = facture == null ? 0 : encaisse(paiements.getOrDefault(facture.getId(), List.of()));
            dus.put(id, new DuVisite(facture == null ? null : facture.getId(), lignes, total, part, encaisse, total - part - encaisse));
        }
        return dus;
    }

    private List<Ligne> lignesPrevues(Ticket ticket, List<Analyse> prescrites) {
        List<Ligne> lignes = new java.util.ArrayList<>();
        if (ticket.getMotifConsultation() != null) {
            lignes.add(new Ligne(ticket.getMotifConsultation().getNom(), 1, Math.round((double) ticket.getMotifConsultation().getPrix()), null));
        }
        for (Analyse analyse : prescrites) lignes.add(ligneAnalyse(analyse));
        return lignes;
    }

    /** Encaissement depuis la caisse centrale : la facture de la visite s'ouvre d'elle-même si besoin. */
    @Transactional
    public VueFacture encaisserVisite(Long ticketId, Encaissement demande, Long caissier) {
        if (factures.findByTicket_Id(ticketId).isEmpty()) ouvrir(ticketId);
        return encaisser(ticketId, demande, caissier);
    }

    /** Le ticket est « payé » tant que sa facture est soldée : listes, tableau de bord et caisse restent d'accord. */
    private void synchroniserTicket(Long ticketId, Facture facture) {
        reglements.flush();
        boolean soldee = total(facture) > 0
                && total(facture) - part(facture) - encaisse(reglements.findByFacture_IdOrderByIdAsc(facture.getId())) <= 0;
        Ticket ticket = tickets.findById(ticketId).orElseThrow();
        if (ticket.isEstPaye() != soldee) {
            ticket.setEstPaye(soldee);
            ticket.setDatePaiement(soldee ? new java.util.Date() : null);
        }
    }

    private Facture facturePourModification(Long ticketId) {
        verrouillerTicket(ticketId);
        return factures.findByTicket_Id(ticketId).orElseThrow(() -> erreur(HttpStatus.NOT_FOUND, "Ouvrez d’abord la facture."));
    }

    private Ticket verrouillerTicket(Long ticketId) {
        Ticket ticket = tickets.findForUpdateById(ticketId).orElseThrow(() -> erreur(HttpStatus.NOT_FOUND, "Ticket introuvable."));
        verifierPatient(ticket);
        return ticket;
    }

    private void verifierPatient(Ticket ticket) {
        if (ticket.getPatient() == null) throw erreur(HttpStatus.CONFLICT, "Associez d’abord un patient au ticket.");
    }

    private void verifierModificationLignes(Facture facture) {
        tiersPayant.verifierModifiable(Source.FACTURE, facture.getTicket().getId());
        if (!reglements.findByFacture_IdOrderByIdAsc(facture.getId()).isEmpty()) {
            throw erreur(HttpStatus.CONFLICT, "Les actes sont figés après le premier encaissement.");
        }
    }

    /** Part de l'organisme payeur (tiers payant) ; le patient ne règle que le reste. */
    private long part(Facture facture) {
        return tiersPayant.part(Source.FACTURE, facture.getTicket().getId(), total(facture));
    }

    /** Resynchronise le ticket après l'ajout ou le retrait d'une prise en charge. */
    @Transactional
    public void priseEnChargeModifiee(Long ticketId) {
        verrouillerTicket(ticketId);
        factures.findByTicket_Id(ticketId).ifPresent(facture -> synchroniserTicket(ticketId, facture));
    }

    private long total(Facture facture) {
        return facture.getLignes().stream().mapToLong(Ligne::montant).sum();
    }

    private Ligne ligne(DemandeLigne demande) {
        if (demande.libelle() == null || demande.libelle().isBlank() || demande.libelle().strip().length() > 120) {
            throw erreur(HttpStatus.BAD_REQUEST, "Indiquez un libellé valable.");
        }
        return new Ligne(demande.libelle().strip(), (int) entier(demande.quantite(), 1, 999),
                entier(demande.prixUnitaire(), 0, 100_000_000), demande.analyseId());
    }

    private Ligne ligneAnalyse(Analyse analyse) {
        String libelle = "Analyse · " + analyse.getTypeAnalyse().getNom();
        return new Ligne(libelle.substring(0, Math.min(120, libelle.length())), 1, analyse.getTarifVisite(), analyse.getId());
    }

    private long entier(BigDecimal valeur, long minimum, long maximum) {
        if (valeur == null || valeur.compareTo(BigDecimal.valueOf(minimum)) < 0
                || valeur.compareTo(BigDecimal.valueOf(maximum)) > 0 || valeur.stripTrailingZeros().scale() > 0) {
            throw erreur(HttpStatus.BAD_REQUEST, "La quantité et les montants en FCFA doivent être des nombres entiers valides.");
        }
        return valeur.longValueExact();
    }

    private long encaisse(List<ReglementFacture> paiements) {
        return paiements.stream().filter(p -> p.getAnnuleLe() == null).mapToLong(ReglementFacture::getMontant).sum();
    }

    private VueFacture vue(Facture facture) {
        var paiements = reglements.findByFacture_IdOrderByIdAsc(facture.getId());
        long total = total(facture);
        long encaisse = encaisse(paiements);
        Long ticketId = facture.getTicket().getId();
        long part = tiersPayant.part(Source.FACTURE, ticketId, total);
        return new VueFacture(facture.getId(), facture.getDateCreation(), List.copyOf(facture.getLignes()),
                total, encaisse, total - part - encaisse, paiements.stream().map(Recu::new).toList(), part,
                tiersPayant.vue(Source.FACTURE, ticketId, total));
    }

    private ResponseStatusException erreur(HttpStatus statut, String message) {
        return new ResponseStatusException(statut, message);
    }

    public record Visite(Long ticketId, String prenom, String nom, boolean dejaEncaisse, Long patientId) {
        Visite(Ticket ticket) {
            this(ticket.getId(), ticket.getPatient().getPrenom(), ticket.getPatient().getNom(), ticket.isEstPaye(),
                    ticket.getPatient().getId());
        }
    }

    public record DuVisite(Long factureId, List<Ligne> lignes, long total, long partAssureur, long encaisse, long reste) {}
    public record DemandeLigne(String libelle, BigDecimal quantite, BigDecimal prixUnitaire, Integer analyseId) {}
    public record Encaissement(BigDecimal montant, Mode mode, UUID reference, String referenceExterne) {}
    public record Annulation(String motif) {}
    public record Dossier(Visite visite, VueFacture facture) {}
    public record VueFacture(@Gestion.Clinique.Samake.Numerotation.Numerote(Gestion.Clinique.Samake.Numerotation.GenreNumero.FACTURE) Long id, Instant dateCreation, List<Ligne> lignes, long total, long encaisse,
                             long reste, List<Recu> paiements, long partAssureur, TiersPayant.Vue priseEnCharge) {}
    public record Recu(@Gestion.Clinique.Samake.Numerotation.Numerote(Gestion.Clinique.Samake.Numerotation.GenreNumero.REGLEMENT) Long id, long montant, Mode mode, Instant datePaiement, Long caissierId, Instant annuleLe,
                       Long annulePar, String motifAnnulation, String referenceExterne) {
        Recu(ReglementFacture reglement) {
            this(reglement.getId(), reglement.getMontant(), reglement.getMode(), reglement.getDatePaiement(),
                    reglement.getCaissierId(), reglement.getAnnuleLe(), reglement.getAnnulePar(), reglement.getMotifAnnulation(),
                    reglement.getReferenceExterne());
        }
    }
}
