package Gestion.Clinique.Samake.Controlleur;

import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.data.domain.Sort;
import Gestion.Clinique.Samake.DTO.PageResultat;
import Gestion.Clinique.Samake.config.ModuleRequis;
import Gestion.Clinique.Samake.Model.ModuleStructure;
import Gestion.Clinique.Samake.DTO.PatientAccueil;
import Gestion.Clinique.Samake.DTO.TicketRequest;
import Gestion.Clinique.Samake.Model.MotifConsultation;
import Gestion.Clinique.Samake.Model.Ticket;
import Gestion.Clinique.Samake.Service.*;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.server.ResponseStatusException;

import java.util.HashMap;
import java.util.List;
import java.util.Map;


@ModuleRequis(ModuleStructure.ACCUEIL)
@RestController
@RequestMapping("/api/receptionniste")
public class ReceptionnisteControlleur {


    @Autowired
    private TicketService ticketService;

    @Autowired
    private MotifConsultationService motifConsultationService;

    @Autowired
    private AnalyseService analyseService;
    @Autowired
    private AdminService adminService;
    @Autowired
    private Gestion.Clinique.Samake.Repository.TicketRepository ticketRepository;


    /** File d'accueil paginée par la base. */
    @GetMapping("/ticket/page")
    public PageResultat<Ticket> pageTicket(@RequestParam(defaultValue = "") String q,
                                             @RequestParam(defaultValue = "0") int page,
                                             @RequestParam(defaultValue = "25") int taille,
                                             @RequestParam(defaultValue = "") String etat,
                                             @RequestParam(defaultValue = "tout") String periode,
                                             @RequestParam(defaultValue = "recent") String ordre,
                                             @org.springframework.security.core.annotation.AuthenticationPrincipal Gestion.Clinique.Samake.Model.Utilisateur moi) {
        // Le plus récent d'abord par défaut ; « ancien » sert la file d'attente (premier arrivé, premier servi).
        Sort tri = Sort.by("ancien".equals(ordre) ? Sort.Direction.ASC : Sort.Direction.DESC, "id");
        String saisie = q == null ? "" : q.strip();
        String terme = saisie.replaceFirst("^(?i)(n[°ºo]\\s*|#)", "");
        Long numero = terme.matches("\\d{1,12}") ? Long.valueOf(terme) : null;
        // « nº 12 » ou « #12 » : ce ticket-là seulement ; « 12 » seul : ce ticket en tête, puis ce qui contient 12.
        boolean exact = numero != null && !terme.equals(saisie);
        java.util.List<String> etats = etatsDe(etat);
        Long medecin = "MES".equals(etat) && moi != null ? moi.getId() : null;
        var resultat = ticketRepository.rechercherFiltre(exact ? "%\u0001%" : PageResultat.motif(terme), numero, etats.isEmpty(), etats.isEmpty() ? java.util.List.of("") : etats,
                medecin, debut(periode), PageResultat.demande(page, taille, tri));
        // Étapes déjà franchies (caisse → triage → consultation) : la file montre l'étape suivante de chaque visite.
        var ids = resultat.getContent().stream().map(Ticket::getId).toList();
        if (!ids.isEmpty()) {
            var tries = ticketRepository.triesParmi(ids);
            var consultes = ticketRepository.consultesParmi(ids);
            resultat.getContent().forEach(t -> { t.setTrie(tries.contains(t.getId())); t.setConsulte(consultes.contains(t.getId())); });
        }
        return PageResultat.de(resultat);
    }

    /** Compteurs des onglets de la file (aujourd'hui, 7 jours ou tout). */
    @GetMapping("/ticket/compteurs")
    public java.util.Map<String, Long> compteurs(@RequestParam(defaultValue = "tout") String periode,
                                                  @org.springframework.security.core.annotation.AuthenticationPrincipal Gestion.Clinique.Samake.Model.Utilisateur moi) {
        java.util.Date depuis = debut(periode);
        java.util.Map<String, Long> n = new java.util.LinkedHashMap<>();
        java.util.Map<String, Long> parEtat = new java.util.HashMap<>();
        for (Object[] ligne : ticketRepository.compterParEtatDepuis(depuis)) parEtat.merge(String.valueOf(ligne[0]), (Long) ligne[1], Long::sum);
        long tous = parEtat.values().stream().mapToLong(Long::longValue).sum();
        n.put("TOUS", tous);
        for (String cle : java.util.List.of("ATTENTE", "PRIS", "CONSULTATION", "TRAITE"))
            n.put(cle, etatsDe(cle).stream().mapToLong(e -> parEtat.getOrDefault(e, 0L)).sum());
        if (moi != null) n.put("MES", ticketRepository.compterDuMedecin(moi.getId(),
                java.util.List.of(Gestion.Clinique.Samake.Model.EtatTicket.PRIS_EN_CHARGE, Gestion.Clinique.Samake.Model.EtatTicket.EN_CONSULTATION), depuis));
        return n;
    }

    static java.util.List<String> etatsDe(String filtre) {
        return switch (filtre == null ? "" : filtre) {
            case "ATTENTE" -> java.util.List.of(Gestion.Clinique.Samake.Model.EtatTicket.EN_ATTENTE, "En attente", "en attente");
            case "PRIS" -> java.util.List.of(Gestion.Clinique.Samake.Model.EtatTicket.PRIS_EN_CHARGE);
            case "CONSULTATION" -> java.util.List.of(Gestion.Clinique.Samake.Model.EtatTicket.EN_CONSULTATION);
            case "TRAITE" -> java.util.List.of(Gestion.Clinique.Samake.Model.EtatTicket.TRAITE);
            case "MES" -> java.util.List.of(Gestion.Clinique.Samake.Model.EtatTicket.PRIS_EN_CHARGE, Gestion.Clinique.Samake.Model.EtatTicket.EN_CONSULTATION);
            default -> java.util.List.of();
        };
    }

    /** « jour » : depuis minuit (heure de Bamako) ; « semaine » : 7 jours ; sinon tout. */
    static java.util.Date debut(String periode) {
        var bamako = java.time.ZoneId.of("Africa/Bamako");
        var aujourdhui = java.time.LocalDate.now(bamako);
        return switch (periode == null ? "" : periode) {
            case "jour" -> java.util.Date.from(aujourdhui.atStartOfDay(bamako).toInstant());
            case "semaine" -> java.util.Date.from(aujourdhui.minusDays(6).atStartOfDay(bamako).toInstant());
            default -> new java.util.Date(0);
        };
    }

    // Endpoint pour récupérer tous les tickets
    @GetMapping(path = "/ticket/afficherTous")
    public List<Ticket> getAllTickets() {
        return ticketService.getAllTickets();
    }

    @GetMapping("/ticket/patients")
    public List<PatientAccueil> rechercherPatients(@RequestParam(defaultValue = "") String recherche) {
        return ticketService.rechercherPatients(recherche);
    }

    /** Répertoire léger pour chercher un patient sans réseau (gardé dans le navigateur de l'accueil, effacé à la déconnexion). */
    @GetMapping("/ticket/patients/repertoire")
    public ResponseEntity<List<PatientAccueil>> repertoirePatients() {
        return ResponseEntity.ok().header(org.springframework.http.HttpHeaders.CACHE_CONTROL, "no-store").body(ticketService.repertoireAccueil());
    }

    // Endpoint pour récupérer un ticket par ID
    @GetMapping("/ticket/afficher/{id}")
    public ResponseEntity<Ticket> getTicketById(@PathVariable Long id) {
        try {
            Ticket ticket = ticketService.getTicketById(id);
            return new ResponseEntity<>(ticket, HttpStatus.OK);
        } catch (ResponseStatusException | DataIntegrityViolationException e) {
            throw e; // la vraie raison du refus, lisible à l'écran
        } catch (Exception e) {
            return new ResponseEntity<>(HttpStatus.NOT_FOUND);
        }
    }

    // Endpoint pour créer un nouveau ticket
    @PostMapping("/ticket/Creer")
    public ResponseEntity<?> ajouterTicket(@RequestBody TicketRequest ticket) {
        try {
            Ticket nouveauTicket = ticketService.ajouterTicket(ticket);
            return ResponseEntity.status(HttpStatus.CREATED).body(nouveauTicket);
        } catch (ResponseStatusException e) {
            return ResponseEntity.status(e.getStatusCode()).body(e.getReason());
        } catch (DataIntegrityViolationException e) {
            throw e; // réponse claire donnée par ErreursLisibles
        } catch (Exception e) {
            return ErreursLisibles.panne("Le ticket n’a pas été créé.", e);
        }
    }

    /** Inscription rapide : la fiche du patient (nom, téléphone) et son ticket en une seule fois. */
    @PostMapping("/ticket/rapide")
    public ResponseEntity<?> ajouterTicketRapide(@RequestBody Gestion.Clinique.Samake.DTO.TicketRapideRequest demande) {
        try {
            return ResponseEntity.status(HttpStatus.CREATED).body(ticketService.ajouterTicketRapide(demande));
        } catch (ResponseStatusException e) {
            return ResponseEntity.status(e.getStatusCode()).body(e.getReason());
        } catch (DataIntegrityViolationException e) {
            throw e; // réponse claire donnée par ErreursLisibles
        } catch (Exception e) {
            return ErreursLisibles.panne("Le ticket n’a pas été créé.", e);
        }
    }

    // Endpoint pour supprimer un ticket par son ID
    @DeleteMapping("/ticket/supprimer/{id}")
    public ResponseEntity<?> supprimerTicket(@PathVariable Long id) { // Changez int en Long
        try {
            ticketService.supprimerTicket(id);
            return ResponseEntity.ok("Le ticket a été supprimé avec succès.");
        } catch (ResponseStatusException e) {
            return ResponseEntity.status(e.getStatusCode()).body(e.getReason());
        } catch (DataIntegrityViolationException e) {
            throw e; // réponse claire donnée par ErreursLisibles
        } catch (Exception e) {
            return ResponseEntity.status(HttpStatus.NOT_FOUND).body(e.getMessage());
        }
    }
    // Endpoint pour modifier un ticket
    @PutMapping("/ticket/modifier/{id}")
    public ResponseEntity<?> modifierTicket(@PathVariable Long id, @RequestBody TicketRequest ticketDetails) {
        try {
            Ticket ticketModifie = ticketService.modifierTicket(id, ticketDetails);
            return ResponseEntity.ok(ticketModifie);
        } catch (ResponseStatusException e) {
            return ResponseEntity.status(e.getStatusCode()).body(e.getReason());
        } catch (DataIntegrityViolationException e) {
            throw e; // réponse claire donnée par ErreursLisibles
        } catch (Exception e) {
            return ResponseEntity.status(HttpStatus.NOT_FOUND).body(e.getMessage());
        }
    }
// Endpoint pour afficher le nombre de ticket en attente
    @GetMapping("/ticket/en-attente")
    public ResponseEntity<Long> getTicketsEnAttente() {
        long nombreTicketsEnAttente = ticketService.getTicketsEnAttente();
        return new ResponseEntity<>(nombreTicketsEnAttente, HttpStatus.OK);
    }

    // Endpoint pour afficher le nombre de ticket en cours
    @GetMapping("/ticket/en-cours")
    public ResponseEntity<Long> getTicketsEnCours() {
        long nombreTicketsEnCours = ticketService.getTicketsEnCours();
        return new ResponseEntity<>(nombreTicketsEnCours, HttpStatus.OK);
    }

    // Endpoint pour afficher le total de ticket
    @GetMapping("/ticket/total")
    public ResponseEntity<Long> getTotalTickets() {
        long totalTickets = ticketService.getTotalTickets();
        return new ResponseEntity<>(totalTickets, HttpStatus.OK);
    }






    // Endpoint pour afficher le nombre de ticket traiter
    @GetMapping("/ticket/traites")
    public ResponseEntity<Long> getTicketsTraites() {
        long nombreTicketsTraites = ticketService.getTicketsTraites();
        return new ResponseEntity<>(nombreTicketsTraites, HttpStatus.OK);
    }

    @GetMapping("/ticket/par-date-creation")
    public ResponseEntity<Map<String, Long>> getTicketsByCreationDate() {
        Map<String, Long> ticketsByCreationDate = ticketService.getTicketsByCreationDate();
        return new ResponseEntity<>(ticketsByCreationDate, HttpStatus.OK);
    }


    // Récupérer tous les motifs de consultation
    @GetMapping(path = "/motifconsultation/afficherTous")
    public List<MotifConsultation> getAllMotifs() {
        return motifConsultationService.getAllMotifs();
    }

    // Récupérer un motif de consultation par ID
    @GetMapping("/motifconsultation/afficherPar/{id}")
    public ResponseEntity<MotifConsultation> getMotifById(@PathVariable int id) {
        try {
            MotifConsultation motif = motifConsultationService.getMotifById(id);
            return new ResponseEntity<>(motif, HttpStatus.OK);
        } catch (ResponseStatusException | DataIntegrityViolationException e) {
            throw e; // la vraie raison du refus, lisible à l'écran
        } catch (Exception e) {
            return new ResponseEntity<>(HttpStatus.NOT_FOUND);
        }
    }

    // Créer un nouveau motif de consultation
    @PostMapping(path = "/motifconsultation/Creer")
    public ResponseEntity<MotifConsultation> createMotif(@RequestBody MotifConsultation motif) {
        try {
            MotifConsultation createdMotif = motifConsultationService.ajouterMotifConsultation(motif);
            return new ResponseEntity<>(createdMotif, HttpStatus.CREATED);
        } catch (org.springframework.web.server.ResponseStatusException e) {
            throw e;
        } catch (Exception e) {
            return new ResponseEntity<>(HttpStatus.BAD_REQUEST);
        }
    }

    // Modifier un motif de consultation
    @PutMapping("/motifconsultation/modifier/{id}")
    public ResponseEntity<MotifConsultation> updateMotif(@PathVariable int id, @RequestBody MotifConsultation motifDetails) {
        try {
            MotifConsultation updatedMotif = motifConsultationService.modifierMotifConsultation(id, motifDetails);
            return new ResponseEntity<>(updatedMotif, HttpStatus.OK);
        } catch (org.springframework.web.server.ResponseStatusException e) {
            throw e;
        } catch (Exception e) {
            return new ResponseEntity<>(HttpStatus.NOT_FOUND);
        }
    }

    // Supprimer un motif de consultation
    @DeleteMapping("/motifconsultation/supprimer/{id}")
    public ResponseEntity<Void> deleteMotif(@PathVariable int id) {
        try {
            motifConsultationService.deleteMotif(id);
            return new ResponseEntity<>(HttpStatus.NO_CONTENT);  // Retourne un statut 204 (No Content) en cas de succès
        } catch (org.springframework.web.server.ResponseStatusException e) {
            throw e;
        } catch (Exception e) {
            return new ResponseEntity<>(HttpStatus.NOT_FOUND);  // Retourne un statut 404 si le motif n'est pas trouvé
        }
    }


    // Endpoint pour afficher le total de ticket
    @GetMapping("/ticket/Patient_total")
    public ResponseEntity<Long> getTotalPatients() {
        long totalPatients = adminService.getTotalPatients();
        return new ResponseEntity<>(totalPatients, HttpStatus.OK);
    }







}
