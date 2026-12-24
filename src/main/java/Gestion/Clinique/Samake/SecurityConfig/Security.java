package Gestion.Clinique.Samake.SecurityConfig;

import Gestion.Clinique.Samake.Service.UtilisateurService;
import jakarta.servlet.DispatcherType;
import lombok.AllArgsConstructor;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.http.HttpMethod;
import org.springframework.http.HttpStatus;
import org.springframework.security.authentication.AuthenticationManager;
import org.springframework.security.authentication.AuthenticationProvider;
import org.springframework.security.authentication.dao.DaoAuthenticationProvider;
import org.springframework.security.config.Customizer;
import org.springframework.security.config.annotation.authentication.configuration.AuthenticationConfiguration;
import org.springframework.security.config.annotation.web.builders.HttpSecurity;
import org.springframework.security.config.annotation.web.configuration.EnableWebSecurity;
import org.springframework.security.config.annotation.web.configurers.AbstractHttpConfigurer;
import org.springframework.security.config.annotation.web.configurers.AuthorizeHttpRequestsConfigurer;
import org.springframework.security.config.http.SessionCreationPolicy;
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.security.web.SecurityFilterChain;
import org.springframework.security.web.authentication.HttpStatusEntryPoint;
import org.springframework.security.web.authentication.UsernamePasswordAuthenticationFilter;

import static Gestion.Clinique.Samake.SecurityConfig.Permission.*;

@Configuration
@EnableWebSecurity
@AllArgsConstructor
public class Security {

    private final JwtAuthFilter jwtAuthFilter;
    private final UtilisateurService utilisateurService;

    @Bean
    public SecurityFilterChain securityFilterChain(HttpSecurity httpSecurity) throws Exception{
        httpSecurity.csrf(AbstractHttpConfigurer::disable)
                .cors(Customizer.withDefaults())
                .authorizeHttpRequests(this::configureAccess)
                .exceptionHandling(config -> config.authenticationEntryPoint(new HttpStatusEntryPoint(HttpStatus.UNAUTHORIZED)))
                .sessionManagement(manager->manager.sessionCreationPolicy(SessionCreationPolicy.STATELESS))
                .authenticationProvider(authenticationProvider()).addFilterBefore(
                        jwtAuthFilter, UsernamePasswordAuthenticationFilter.class
                );
        return httpSecurity.build();
    }

    private void configureAccess(AuthorizeHttpRequestsConfigurer<HttpSecurity>.AuthorizationManagerRequestMatcherRegistry requests) {
        requests.dispatcherTypeMatchers(DispatcherType.ERROR).permitAll()
                .requestMatchers(HttpMethod.POST, "/api/auth/login").permitAll()
                .requestMatchers(HttpMethod.GET, "/api/auth/ping").permitAll()
                .requestMatchers(HttpMethod.POST, "/api/auth/plateforme").permitAll()
                .requestMatchers(HttpMethod.POST, "/api/auth/inscription-structure").permitAll()
                // Mot de passe oublié : réponse identique que le compte existe ou non, tentatives limitées.
                .requestMatchers(HttpMethod.POST, "/api/auth/mot-de-passe-oublie", "/api/auth/reinitialiser-mot-de-passe").permitAll()
                // Historique d'une fiche : le contrôleur vérifie le droit de lire cette fiche.
                .requestMatchers(HttpMethod.GET, "/api/journal", "/api/journal/**").authenticated()
                .requestMatchers(HttpMethod.GET, "/api/auth/permissions").authenticated()
                .requestMatchers(HttpMethod.GET, "/api/auth/moi").authenticated()
                .requestMatchers(HttpMethod.PUT, "/api/auth/mot-de-passe").authenticated()
                .requestMatchers(HttpMethod.POST, "/api/auth/logout").authenticated()
                .requestMatchers(HttpMethod.GET, "/api/structure").authenticated()
                .requestMatchers(HttpMethod.PUT, "/api/structure").hasRole("ADMIN")
                .requestMatchers(HttpMethod.POST, "/api/structure/logo", "/api/structure/cachet").hasRole("ADMIN")
                .requestMatchers(HttpMethod.GET, "/api/structure/logo", "/api/structure/cachet").authenticated()
                .requestMatchers(HttpMethod.POST, "/api/paiements/notifications/mobile-money").permitAll()
                .requestMatchers(HttpMethod.GET, "/api/abonnement/etat").authenticated()
                .requestMatchers("/api/abonnement", "/api/abonnement/**").hasRole("ADMIN")
                .requestMatchers("/api/plateforme/**").hasRole("ADMIN")
                .requestMatchers(HttpMethod.POST, "/api/admin/roles/**").denyAll()
                .requestMatchers(HttpMethod.PUT, "/api/admin/roles/**").denyAll()
                .requestMatchers(HttpMethod.DELETE, "/api/admin/roles/**").denyAll()
                .requestMatchers("/api/patient/**").hasRole("PATIENT")
                .requestMatchers(HttpMethod.GET, "/files/{filename}").authenticated()
                .requestMatchers("/files", "/upload").hasRole("ADMIN");

        // Specific actions take precedence over the service rules below.
        allow(requests, PATIENTS_READ, HttpMethod.GET, "/api/admin/utilisateurs/patients/count",
                "/api/receptionniste/ticket/Patient_total");
        allow(requests, PATIENTS_CREATE, HttpMethod.POST, "/api/admin/ajouter/Patient");
        allow(requests, PATIENTS_UPDATE, HttpMethod.PUT, "/api/admin/modifier/Patient/{id}");
        requests.requestMatchers("/api/admin/**").hasRole("ADMIN");

        // Fiche d'identification (« ? » à côté d'un nom) : utile à tout service qui reçoit le patient.
        requests.requestMatchers(HttpMethod.GET, "/api/medecin/patients/{id}/identification")
                .hasAnyAuthority("ROLE_ADMIN", PATIENTS_READ.code(), ACCUEIL_READ.code(), CONSULTATIONS_READ.code(), CAISSE_READ.code(),
                        LABORATOIRE_READ.code(), PHARMACIE_READ.code(), HOSPITALISATION_READ.code(), SOINS_READ.code(),
                        MATERNITE_READ.code(), TRIAGE_READ.code(), REEDUCATION_READ.code());
        requests.requestMatchers(HttpMethod.GET, "/api/receptionniste/ticket/patients", "/api/receptionniste/ticket/patients/repertoire")
                .hasAnyAuthority("ROLE_ADMIN", ACCUEIL_CREATE.code(), ACCUEIL_UPDATE.code());
        // Prise en charge, remise et clôture d'un ticket : le médecin (ou la direction), pas l'accueil.
        allow(requests, CONSULTATIONS_CREATE, HttpMethod.PUT, "/api/medecin/ticket/prise-en-charge/{id}", "/api/medecin/ticket/suivant",
                "/api/medecin/ticket/liberer/{id}", "/api/medecin/ticket/traiter/{id}");
        // Motifs de consultation (et leur tarif) : la direction, ou qui elle désigne (ACCUEIL.MOTIFS).
        for (HttpMethod m : new HttpMethod[]{HttpMethod.POST, HttpMethod.PUT, HttpMethod.DELETE})
            allow(requests, ACCUEIL_MOTIFS, m, "/api/receptionniste/motifconsultation/**", "/api/medecin/motifconsultation/**",
                    "/api/medecin/MotifConsultation/**");
        allowCrud(requests, ACCUEIL_READ, ACCUEIL_CREATE, ACCUEIL_UPDATE, ACCUEIL_DELETE,
                "/api/receptionniste/ticket/**", "/api/receptionniste/motifconsultation/**",
                "/api/medecin/ticket/**", "/api/medecin/MotifConsultation/**", "/api/medecin/motifconsultation/**");
        allowCrud(requests, PATIENTS_READ, PATIENTS_CREATE, PATIENTS_UPDATE, PATIENTS_DELETE, "/api/medecin/patients/**");
        allowCrud(requests, CONSULTATIONS_READ, CONSULTATIONS_CREATE, CONSULTATIONS_UPDATE, CONSULTATIONS_DELETE,
                "/api/medecin/Consultation/**");
        // Certificats, arrêts de travail, lettres : mêmes droits que la consultation ; une pièce ne se modifie pas, elle s'annule.
        allow(requests, CONSULTATIONS_READ, HttpMethod.GET, "/api/documents-medicaux/patients/{id}", "/api/documents-medicaux/{id}/pdf");
        allow(requests, CONSULTATIONS_CREATE, HttpMethod.POST, "/api/documents-medicaux", "/api/documents-medicaux/{id}/annuler");
        // Retirer une ligne mal écrite, c'est corriger l'ordonnance ; une ligne délivrée en pharmacie reste refusée.
        allow(requests, PRESCRIPTIONS_UPDATE, HttpMethod.DELETE, "/api/medecin/prescriptionDetail/supprimer/{id}");
        // Chacun retire son propre cachet avec le droit qui lui a permis de le déposer.
        allow(requests, PRESCRIPTIONS_CREATE, HttpMethod.DELETE, "/api/medecin/prescriptions/mon-cachet");
        allowCrud(requests, PRESCRIPTIONS_READ, PRESCRIPTIONS_CREATE, PRESCRIPTIONS_UPDATE, PRESCRIPTIONS_DELETE,
                "/api/medecin/prescriptions/**", "/api/medecin/prescriptionDetail/**");
        // Ancien registre des analyses : saisie réservée au laboratoire ; le médecin demande depuis la consultation.
        allow(requests, LABORATOIRE_UPDATE, HttpMethod.POST, "/api/medecin/analyses/**");
        // Ancien registre des résultats et catalogue : réservés à la paillasse (saisie) et au biologiste (catalogue, tarifs).
        allowCrud(requests, LABORATOIRE_UPDATE, LABORATOIRE_UPDATE, LABORATOIRE_UPDATE, LABORATOIRE_UPDATE, "/api/laborantin/resultats-examens/**");
        for (HttpMethod m : new HttpMethod[]{HttpMethod.POST, HttpMethod.PUT, HttpMethod.DELETE})
            allow(requests, LABORATOIRE_VALIDER, m, "/api/laborantin/CategorieAnalyse/**", "/api/laborantin/type-analyses/**");
        allowCrud(requests, LABORATOIRE_READ, LABORATOIRE_CREATE, LABORATOIRE_UPDATE, LABORATOIRE_DELETE,
                "/api/medecin/analyses/**", "/api/laborantin/CategorieAnalyse/**",
                "/api/laborantin/type-analyses/**", "/api/laborantin/analyses/**", "/api/laborantin/resultats-examens/**");
        allowCrud(requests, RENDEZ_VOUS_READ, RENDEZ_VOUS_CREATE, RENDEZ_VOUS_UPDATE, RENDEZ_VOUS_DELETE, "/api/agenda", "/api/agenda/**");
        // Liste des médecins (nom, spécialité, charge du jour) : tout le personnel ; le contrôleur écarte les patients.
        requests.requestMatchers(HttpMethod.GET, "/api/personnel/medecins").authenticated();

        allow(requests, TRIAGE_READ, HttpMethod.GET, "/api/triage/tickets/{id}");
        allow(requests, TRIAGE_CREATE, HttpMethod.POST, "/api/triage/tickets/{id}");
        allow(requests, TRIAGE_UPDATE, HttpMethod.PUT, "/api/triage/tickets/{id}");
        // Dossier protégé : ouverture par mot de passe ; la gestion des médecins associés est vérifiée par le service.
        allow(requests, DOSSIER_READ, HttpMethod.POST, "/api/dossiers/{patientId}/ouvrir", "/api/dossiers/{patientId}/acces");
        allow(requests, DOSSIER_READ, HttpMethod.GET, "/api/dossiers/{patientId}/acces");
        allow(requests, DOSSIER_READ, HttpMethod.DELETE, "/api/dossiers/{patientId}/acces/{medecinId}");
        allow(requests, DOSSIER_READ, HttpMethod.PUT, "/api/dossiers/{patientId}/proprietaire");
        allow(requests, DOSSIER_READ, HttpMethod.GET, "/api/dossiers/{patientId}", "/api/cim10");
        allow(requests, DOSSIER_CREATE, HttpMethod.POST, "/api/dossiers/{patientId}/allergies",
                "/api/dossiers/{patientId}/antecedents", "/api/dossiers/{patientId}/diagnostics");
        allow(requests, DOSSIER_UPDATE, HttpMethod.POST, "/api/dossiers/{patientId}/allergies/{id}/retirer",
                "/api/dossiers/{patientId}/antecedents/{id}/retirer", "/api/dossiers/{patientId}/diagnostics/{id}/confirmer",
                "/api/dossiers/{patientId}/diagnostics/{id}/annuler");
        // Dépenses de la structure : saisie, validation par la direction, paiement tracé, budgets.
        requests.requestMatchers(HttpMethod.POST, "/api/rapports/mensuel/{mois}/valider", "/api/rapports/mensuel/{mois}/transmis",
                "/api/rapports/mensuel/{mois}/rouvrir").hasRole("ADMIN");
        requests.requestMatchers(HttpMethod.PUT, "/api/rapports/parametres").hasRole("ADMIN");
        allow(requests, RAPPORTS_READ, HttpMethod.GET, "/api/rapports/mensuel", "/api/rapports/mensuel/historique", "/api/rapports/mensuel/{mois}/csv",
                "/api/rapports/mensuel/{mois}/dhis2", "/api/rapports/parametres");
        requests.requestMatchers(HttpMethod.PUT, "/api/vaccination/calendrier/{id}").hasRole("ADMIN");
        allow(requests, VACCINATION_READ, HttpMethod.GET, "/api/vaccination/calendrier", "/api/vaccination/patients/{id}/carnet",
                "/api/vaccination/suivi", "/api/vaccination/tableau");
        allow(requests, VACCINATION_CREATE, HttpMethod.POST, "/api/vaccination/patients/{id}/doses", "/api/vaccination/patients/{id}/relances");
        allow(requests, VACCINATION_UPDATE, HttpMethod.POST, "/api/vaccination/doses/{id}/annuler");
        // Avant la règle PUT /api/depenses/{id}, qui l'engloberait.
        requests.requestMatchers(HttpMethod.PUT, "/api/depenses/parametres").hasRole("ADMIN");
        allow(requests, DEPENSES_READ, HttpMethod.GET, "/api/depenses", "/api/depenses/tableau", "/api/depenses/a-valider",
                "/api/depenses/a-payer", "/api/depenses/services", "/api/depenses/{id}", "/api/depenses/{id}/justificatif",
                "/api/depenses/categories", "/api/depenses/fournisseurs", "/api/depenses/recurrentes", "/api/depenses/parametres");
        allow(requests, DEPENSES_CREATE, HttpMethod.POST, "/api/depenses", "/api/depenses/{id}/justificatif", "/api/depenses/fournisseurs",
                "/api/depenses/recurrentes/{id}/enregistrer");
        allow(requests, DEPENSES_CREATE, HttpMethod.PUT, "/api/depenses/{id}", "/api/depenses/fournisseurs/{id}");
        allow(requests, DEPENSES_VALIDER, HttpMethod.POST, "/api/depenses/{id}/valider", "/api/depenses/{id}/rejeter",
                "/api/depenses/{id}/annuler", "/api/depenses/categories", "/api/depenses/recurrentes");
        allow(requests, DEPENSES_VALIDER, HttpMethod.PUT, "/api/depenses/categories/{id}", "/api/depenses/recurrentes/{id}");
        allow(requests, DEPENSES_PAYER, HttpMethod.POST, "/api/depenses/{id}/payer");
        // Caisse centrale : file unique des impayés de tous les services, reçu unique, journal. Seule la caisse encaisse.
        allow(requests, CAISSE_READ, HttpMethod.GET, "/api/caisse/modes");
        allow(requests, CAISSE_READ, HttpMethod.GET, "/api/caisse/sessions", "/api/caisse/sessions/courante", "/api/caisse/sessions/{id}");
        allow(requests, CAISSE_CREATE, HttpMethod.POST, "/api/caisse/sessions/ouvrir", "/api/caisse/sessions/{id}/cloturer");
        requests.requestMatchers(HttpMethod.POST, "/api/caisse/sessions/{id}/viser").hasRole("ADMIN");
        allow(requests, CAISSE_READ, HttpMethod.GET, "/api/caisse/file", "/api/caisse/patients/{id}", "/api/caisse/recus",
                "/api/caisse/patients/{id}/recus", "/api/caisse/recus/patients", "/api/caisse/recus/{id}", "/api/caisse/tarifs");
        allow(requests, CAISSE_CREATE, HttpMethod.POST, "/api/caisse/patients/{id}/encaissements");
        allow(requests, CAISSE_UPDATE, HttpMethod.POST, "/api/caisse/recus/{id}/annuler");
        requests.requestMatchers(HttpMethod.PUT, "/api/caisse/tarifs").hasRole("ADMIN");
        // Les services voient si le patient a payé, sans pouvoir encaisser.
        requests.requestMatchers(HttpMethod.GET, "/api/caisse/patients/{id}/situation")
                .hasAnyAuthority("ROLE_ADMIN", CAISSE_READ.code(), CONSULTATIONS_READ.code(), LABORATOIRE_READ.code(), PHARMACIE_READ.code(),
                        HOSPITALISATION_READ.code(), SOINS_READ.code(), MATERNITE_READ.code(), REEDUCATION_READ.code(), ACCUEIL_READ.code());
        allow(requests, CAISSE_READ, HttpMethod.GET, "/api/caisse/tickets", "/api/caisse/tickets/{id}");
        allow(requests, CAISSE_FACTURER, HttpMethod.POST, "/api/caisse/tickets/{id}/facture",
                "/api/caisse/tickets/{id}/facture/lignes", "/api/caisse/tickets/{id}/facture/lignes/{position}/retirer");
        allow(requests, CAISSE_CREATE, HttpMethod.POST, "/api/caisse/tickets/{id}/facture/paiements");
        allow(requests, CAISSE_UPDATE, HttpMethod.POST, "/api/caisse/tickets/{id}/facture/paiements/{idPaiement}/annuler");
        allow(requests, LABORATOIRE_READ, HttpMethod.GET, "/api/laboratoire/demandes", "/api/laboratoire/demandes/{id}",
                "/api/laboratoire/demandes/{id}/rapports/{revision}",
                "/api/laboratoire/comptes-rendus/{consultationId}", "/api/laboratoire/catalogue", "/api/laboratoire/comptes-rendus");
        allow(requests, LABORATOIRE_READ, HttpMethod.POST, "/api/laboratoire/comptes-rendus/impressions");
        // Aide à la saisie (références, antériorités) : pour la paillasse seulement.
        allow(requests, LABORATOIRE_UPDATE, HttpMethod.GET, "/api/laboratoire/demandes/{id}/contexte");
        allow(requests, LABORATOIRE_VALIDER, HttpMethod.POST, "/api/laboratoire/catalogue/importer");
        allow(requests, LABORATOIRE_VALIDER, HttpMethod.PUT, "/api/laboratoire/types/{id}/catalogue");
        allow(requests, LABORATOIRE_CREATE, HttpMethod.POST, "/api/laboratoire/demandes", "/api/laboratoire/demandes/lot");
        allow(requests, LABORATOIRE_READ, HttpMethod.GET, "/api/laboratoire/dictionnaire");
        allow(requests, LABORATOIRE_VALIDER, HttpMethod.POST, "/api/laboratoire/categories/usuelles");
        allow(requests, LABORATOIRE_READ, HttpMethod.GET, "/api/laboratoire/bilans", "/api/laboratoire/bilans/suggestions",
                "/api/laboratoire/etiquettes", "/api/laboratoire/delais", "/api/laboratoire/echantillons/{code}");
        allow(requests, LABORATOIRE_VALIDER, HttpMethod.POST, "/api/laboratoire/bilans", "/api/laboratoire/bilans/suggestions/{code}");
        allow(requests, LABORATOIRE_VALIDER, HttpMethod.PUT, "/api/laboratoire/bilans/{id}", "/api/laboratoire/types/{id}/delais");
        allow(requests, LABORATOIRE_VALIDER, HttpMethod.DELETE, "/api/laboratoire/bilans/{id}");
        requests.requestMatchers(HttpMethod.PUT, "/api/laboratoire/demandes/{id}/priorite")
                .hasAnyAuthority("ROLE_ADMIN", LABORATOIRE_CREATE.code(), LABORATOIRE_UPDATE.code(), LABORATOIRE_VALIDER.code());
        allow(requests, LABORATOIRE_UPDATE, HttpMethod.POST, "/api/laboratoire/demandes/prelever-lot", "/api/laboratoire/echantillons/reception");
        allow(requests, LABORATOIRE_READ, HttpMethod.GET, "/api/laboratoire/qualite/appareils", "/api/laboratoire/qualite/appareils/{id}/interventions",
                "/api/laboratoire/qualite/disponibles", "/api/laboratoire/qualite/controles", "/api/laboratoire/qualite/controles/{id}/mesures");
        allow(requests, LABORATOIRE_VALIDER, HttpMethod.POST, "/api/laboratoire/qualite/appareils", "/api/laboratoire/qualite/controles");
        allow(requests, LABORATOIRE_VALIDER, HttpMethod.PUT, "/api/laboratoire/qualite/appareils/{id}", "/api/laboratoire/qualite/controles/{id}");
        allow(requests, LABORATOIRE_UPDATE, HttpMethod.POST, "/api/laboratoire/qualite/appareils/{id}/interventions",
                "/api/laboratoire/qualite/controles/{id}/mesures");
        allow(requests, LABORATOIRE_UPDATE, HttpMethod.PUT, "/api/laboratoire/qualite/mesures/{id}/action");
        allow(requests, LABORATOIRE_UPDATE, HttpMethod.POST, "/api/laboratoire/demandes/{id}/prelever",
                "/api/laboratoire/demandes/{id}/saisir", "/api/laboratoire/demandes/{id}/annuler",
                "/api/laboratoire/demandes/{id}/reception");
        allow(requests, LABORATOIRE_VALIDER, HttpMethod.POST, "/api/laboratoire/demandes/{id}/valider",
                "/api/laboratoire/demandes/{id}/retour", "/api/laboratoire/demandes/{id}/rectifier");
        requests.requestMatchers(HttpMethod.POST, "/api/laboratoire/demandes/{id}/classer")
                .hasAnyAuthority(LABORATOIRE_UPDATE.code(), LABORATOIRE_VALIDER.code());
        allow(requests, LABORATOIRE_READ, HttpMethod.GET, "/api/laboratoire/types/{id}/references",
                "/api/tableau-de-bord/laboratoire");
        allow(requests, LABORATOIRE_VALIDER, HttpMethod.PUT, "/api/laboratoire/types/{id}/references");
        allow(requests, LABORATOIRE_VALIDER, HttpMethod.GET, "/api/laboratoire/types/{id}/references/modele");
        allow(requests, LABORATOIRE_VALIDER, HttpMethod.POST, "/api/laboratoire/types/{id}/references/imports");
        allow(requests, LABORATOIRE_READ, HttpMethod.GET, "/api/laboratoire/suivis-critiques", "/api/laboratoire/suivis-critiques/total");
        allow(requests, LABORATOIRE_VALIDER, HttpMethod.POST, "/api/laboratoire/suivis-critiques/{id}/contacts");
        allow(requests, CAISSE_READ, HttpMethod.GET, "/api/tableau-de-bord/caisse", "/api/tableau-de-bord/caisse/total");
        allow(requests, CAISSE_READ, HttpMethod.GET, "/api/caisse/tickets/{id}/analyses");
        allow(requests, CAISSE_FACTURER, HttpMethod.POST, "/api/caisse/tickets/{id}/facture/analyses/{analyseId}");
        allow(requests, PHARMACIE_READ, HttpMethod.GET, "/api/pharmacie/lots", "/api/pharmacie/ordonnances/a-servir", "/api/pharmacie/ordonnances/{id}",
                "/api/pharmacie/medicaments", "/api/pharmacie/alertes", "/api/pharmacie/alertes/stock-bas",
                "/api/pharmacie/alertes/peremptions", "/api/pharmacie/alertes/perimes", "/api/pharmacie/mouvements");
        allow(requests, PHARMACIE_STOCK, HttpMethod.POST, "/api/pharmacie/lots", "/api/pharmacie/medicaments",
                "/api/pharmacie/lots/{id}/sortie", "/api/pharmacie/lots/{id}/inventaire");
        allow(requests, PHARMACIE_STOCK, HttpMethod.PUT, "/api/pharmacie/medicaments/{id}");
        allow(requests, CAISSE_CREATE, HttpMethod.POST, "/api/pharmacie/ordonnances/{id}/paiements");
        allow(requests, CAISSE_UPDATE, HttpMethod.POST, "/api/pharmacie/ordonnances/{id}/paiements/{reglement}/annuler");
        allow(requests, PHARMACIE_CREATE, HttpMethod.POST, "/api/pharmacie/ordonnances/{id}/delivrances");
        allow(requests, PHARMACIE_UPDATE, HttpMethod.POST, "/api/pharmacie/ordonnances/{id}/delivrances/{mouvement}/annuler");
        allow(requests, HOSPITALISATION_READ, HttpMethod.GET, "/api/hospitalisation/plan", "/api/hospitalisation/sejours",
                "/api/hospitalisation/sejours/{id}", "/api/hospitalisation/sejours/{id}/compte-rendu");
        allow(requests, HOSPITALISATION_GERER, HttpMethod.POST, "/api/hospitalisation/unites", "/api/hospitalisation/chambres",
                "/api/hospitalisation/lits");
        allow(requests, HOSPITALISATION_GERER, HttpMethod.PUT, "/api/hospitalisation/unites/{id}", "/api/hospitalisation/chambres/{id}",
                "/api/hospitalisation/lits/{id}");
        allow(requests, HOSPITALISATION_CREATE, HttpMethod.POST, "/api/hospitalisation/sejours");
        allow(requests, HOSPITALISATION_UPDATE, HttpMethod.PUT, "/api/hospitalisation/sejours/{id}");
        allow(requests, HOSPITALISATION_UPDATE, HttpMethod.POST, "/api/hospitalisation/lits/{id}/etat",
                "/api/hospitalisation/sejours/{id}/transfert", "/api/hospitalisation/sejours/{id}/sortie",
                "/api/hospitalisation/sejours/{id}/actes", "/api/hospitalisation/sejours/{id}/actes/{acte}/annuler");
        allow(requests, CAISSE_CREATE, HttpMethod.POST, "/api/hospitalisation/sejours/{id}/paiements");
        allow(requests, CAISSE_UPDATE, HttpMethod.POST, "/api/hospitalisation/sejours/{id}/paiements/{reglement}/annuler");
        allow(requests, ASSURANCES_READ, HttpMethod.GET, "/api/assurances/organismes", "/api/assurances/patients/{patientId}/couvertures",
                "/api/assurances/prises-en-charge/{source}/{id}", "/api/assurances/creances", "/api/assurances/organismes/{id}/a-facturer",
                "/api/assurances/bordereaux", "/api/assurances/bordereaux/{id}");
        allow(requests, ASSURANCES_CREATE, HttpMethod.POST, "/api/assurances/patients/{patientId}/couvertures",
                "/api/assurances/couvertures/{id}/resilier", "/api/assurances/prises-en-charge/{source}/{id}");
        allow(requests, ASSURANCES_CREATE, HttpMethod.DELETE, "/api/assurances/prises-en-charge/{source}/{id}");
        allow(requests, ASSURANCES_GERER, HttpMethod.POST, "/api/assurances/organismes", "/api/assurances/conventions",
                "/api/assurances/bordereaux", "/api/assurances/bordereaux/{id}/lignes/{ligne}/retirer",
                "/api/assurances/bordereaux/{id}/abandonner", "/api/assurances/bordereaux/{id}/envoyer",
                "/api/assurances/bordereaux/{id}/lignes/{ligne}/rejet");
        allow(requests, ASSURANCES_GERER, HttpMethod.PUT, "/api/assurances/organismes/{id}", "/api/assurances/conventions/{id}");
        allow(requests, CAISSE_CREATE, HttpMethod.POST, "/api/assurances/bordereaux/{id}/paiements");
        allow(requests, CAISSE_UPDATE, HttpMethod.POST, "/api/assurances/bordereaux/{id}/paiements/{paiement}/annuler");
        allow(requests, SOINS_READ, HttpMethod.GET, "/api/soins/tableau", "/api/soins/sejours/{id}", "/api/soins/sejours/{id}/temperature",
                "/api/soins/consignes", "/api/soins/consignes/patients/{id}", "/api/soins/consignes/{id}/audio",
                "/api/soins/consignes/messages/{id}/audio");
        // L'équipe répond au médecin, le médecin précise sa consigne.
        requests.requestMatchers(HttpMethod.POST, "/api/soins/consignes/{id}/messages")
                .hasAnyAuthority(SOINS_CREATE.code(), SOINS_PRESCRIRE.code());
        allow(requests, SOINS_PRESCRIRE, HttpMethod.GET, "/api/soins/medicaments");
        allow(requests, SOINS_PRESCRIRE, HttpMethod.POST, "/api/soins/sejours/{id}/lignes", "/api/soins/lignes/{id}/arret",
                "/api/soins/consignes", "/api/soins/consignes/{id}/annuler", "/api/soins/consignes/{id}/lue");
        allow(requests, SOINS_CREATE, HttpMethod.POST, "/api/soins/lignes/{id}/administrations", "/api/soins/administrations/{id}/annuler",
                "/api/soins/sejours/{id}/constantes", "/api/soins/sejours/{id}/transmissions",
                "/api/soins/consignes/{id}/reponse", "/api/soins/consignes/{id}/faite");
        allow(requests, MATERNITE_READ, HttpMethod.GET, "/api/maternite/tableau", "/api/maternite/referentiels", "/api/maternite/grossesses/{id}",
                "/api/maternite/patients/{id}/grossesses", "/api/maternite/patients/{id}/pf");
        allow(requests, MATERNITE_READ, HttpMethod.GET, "/api/maternite/grossesses", "/api/maternite/grossesses/{id}/fiche",
                "/api/maternite/patients/{id}/antecedents", "/api/maternite/femmes/{id}", "/api/maternite/enfants/{id}",
                "/api/maternite/patients/{id}/naissance");
        allow(requests, MATERNITE_CREATE, HttpMethod.PUT, "/api/maternite/grossesses/{id}/fiche", "/api/maternite/nouveau-nes/{id}/examen");
        allow(requests, MATERNITE_CREATE, HttpMethod.POST, "/api/maternite/patients/{id}/antecedents");
        allow(requests, MATERNITE_UPDATE, HttpMethod.PUT, "/api/maternite/antecedents/{id}");
        allow(requests, MATERNITE_UPDATE, HttpMethod.DELETE, "/api/maternite/antecedents/{id}");
        allow(requests, MATERNITE_CREATE, HttpMethod.POST, "/api/maternite/grossesses", "/api/maternite/grossesses/{id}/consultations",
                "/api/maternite/grossesses/{id}/accouchement", "/api/maternite/grossesses/{id}/suites", "/api/maternite/grossesses/{id}/examens",
                "/api/maternite/grossesses/{id}/surveillances", "/api/maternite/patients/{id}/pf",
                "/api/maternite/grossesses/{id}/partographe");
        allow(requests, MATERNITE_CREATE, HttpMethod.PUT, "/api/maternite/grossesses/{id}/ptme", "/api/maternite/grossesses/{id}/admission");
        allow(requests, LABORATOIRE_CREATE, HttpMethod.POST, "/api/maternite/grossesses/{id}/laboratoire");
        allow(requests, LABORATOIRE_READ, HttpMethod.GET, "/api/maternite/grossesses/{id}/laboratoire");
        allow(requests, MATERNITE_UPDATE, HttpMethod.PUT, "/api/maternite/grossesses/{id}", "/api/maternite/consultations/{id}",
                "/api/maternite/examens/{id}", "/api/maternite/accouchements/{id}", "/api/maternite/nouveau-nes/{id}",
                "/api/maternite/surveillances/{id}", "/api/maternite/suites/{id}", "/api/maternite/pf/{id}", "/api/maternite/partographe/{id}");
        allow(requests, MATERNITE_UPDATE, HttpMethod.DELETE, "/api/maternite/examens/{id}", "/api/maternite/surveillances/{id}",
                "/api/maternite/partographe/{id}");
        allow(requests, MATERNITE_UPDATE, HttpMethod.POST, "/api/maternite/grossesses/{id}/interruption", "/api/maternite/consultations/{id}/annuler",
                "/api/maternite/pf/{id}/annuler");
        allow(requests, REEDUCATION_READ, HttpMethod.GET, "/api/reeducation/tableau", "/api/reeducation/references", "/api/reeducation/therapeutes",
                "/api/reeducation/planning", "/api/reeducation/programmes", "/api/reeducation/programmes/a-regler", "/api/reeducation/programmes/{id}",
                "/api/reeducation/patients/{id}/programmes", "/api/reeducation/prescriptions", "/api/reeducation/prescriptions/{id}",
                "/api/reeducation/patients/{id}/prescriptions", "/api/reeducation/pilotage");
        allow(requests, REEDUCATION_CREATE, HttpMethod.POST, "/api/reeducation/programmes", "/api/reeducation/programmes/{id}/bilans",
                "/api/reeducation/programmes/{id}/seances", "/api/reeducation/programmes/{id}/seances/serie",
                "/api/reeducation/seances/{id}/realiser", "/api/reeducation/seances/{id}/absence", "/api/reeducation/seances/{id}/annuler",
                "/api/reeducation/seances/{id}/deplacer", "/api/reeducation/prescriptions", "/api/reeducation/prescriptions/{id}/accueillir",
                "/api/reeducation/prescriptions/{id}/annuler", "/api/reeducation/programmes/{id}/objectifs", "/api/reeducation/objectifs/{id}/evaluer");
        allow(requests, REEDUCATION_CREATE, HttpMethod.PUT, "/api/reeducation/objectifs/{id}", "/api/reeducation/bilans/{id}");
        allow(requests, REEDUCATION_UPDATE, HttpMethod.PUT, "/api/reeducation/programmes/{id}");
        allow(requests, REEDUCATION_UPDATE, HttpMethod.POST, "/api/reeducation/programmes/{id}/statut", "/api/reeducation/programmes/{id}/sortie",
                "/api/reeducation/prescriptions/{id}/refuser");
        allow(requests, CAISSE_CREATE, HttpMethod.POST, "/api/reeducation/programmes/{id}/paiements");
        allow(requests, CAISSE_UPDATE, HttpMethod.POST, "/api/reeducation/programmes/{id}/paiements/{reglement}/annuler");
        // Assistant : audit, guide et statistiques pour la direction ; la conversation pour tout le personnel
        // (le service refuse les comptes patients et vérifie ensuite les droits de chaque action).
        requests.requestMatchers("/api/assistant/audit", "/api/assistant/audit/**", "/api/assistant/guide",
                "/api/assistant/statistiques").hasRole("ADMIN");
        requests.requestMatchers(HttpMethod.POST, "/api/assistant/message").authenticated();
        requests.requestMatchers(HttpMethod.POST, "/api/assistant/avis", "/api/assistant/oublier").authenticated();
        // « À traiter » : le contrôleur filtre chaque carte selon les droits et refuse les comptes patients.
        requests.requestMatchers(HttpMethod.GET, "/api/tableau-de-bord/a-traiter").authenticated();
        // Retours des structures (problèmes, idées) : tout le personnel ; le service écarte patients et plateforme.
        requests.requestMatchers("/api/retours", "/api/retours/**").authenticated();
        requests.anyRequest().denyAll();
    }

    private void allowCrud(AuthorizeHttpRequestsConfigurer<HttpSecurity>.AuthorizationManagerRequestMatcherRegistry requests, Permission read, Permission create,
                           Permission update, Permission delete, String... paths) {
        allow(requests, read, HttpMethod.GET, paths);
        allow(requests, create, HttpMethod.POST, paths);
        allow(requests, update, HttpMethod.PUT, paths);
        allow(requests, delete, HttpMethod.DELETE, paths);
    }

    private void allow(AuthorizeHttpRequestsConfigurer<HttpSecurity>.AuthorizationManagerRequestMatcherRegistry requests, Permission permission,
                       HttpMethod method, String... paths) {
        requests.requestMatchers(method, paths).hasAnyAuthority("ROLE_ADMIN", permission.code());
    }

    @Bean
    public AuthenticationProvider authenticationProvider(){
        DaoAuthenticationProvider daoAuthenticationProvider = new DaoAuthenticationProvider(utilisateurService);
        daoAuthenticationProvider.setPasswordEncoder(passwordEncoder());
        return daoAuthenticationProvider;
    }

    @Bean
    public PasswordEncoder passwordEncoder(){
        return new BCryptPasswordEncoder();
    }

    @Bean
    public AuthenticationManager authenticationManager(AuthenticationConfiguration authenticationConfiguration) throws Exception{
        return authenticationConfiguration.getAuthenticationManager();
    }
}
