package Gestion.Clinique.Samake.Rapport;

import Gestion.Clinique.Samake.Journal.JournalService;
import Gestion.Clinique.Samake.Model.ModuleStructure;
import Gestion.Clinique.Samake.Model.Structure;
import Gestion.Clinique.Samake.Model.Utilisateur;
import Gestion.Clinique.Samake.Service.StructureAccess;
import Gestion.Clinique.Samake.Vaccination.VaccinationService;
import tools.jackson.databind.ObjectMapper;
import jakarta.persistence.EntityManager;
import jakarta.persistence.PersistenceContext;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

import java.text.Normalizer;
import java.time.*;
import java.time.temporal.ChronoUnit;
import java.util.*;
import java.util.function.Predicate;
import java.util.regex.Pattern;

/**
 * Rapport mensuel d'activités (RMA) du système d'information sanitaire (SNIS / DHIS2), produit automatiquement à partir
 * de ce qui est saisi dans le logiciel : consultations curatives par âge et sexe, principales affections (CIM-10),
 * paludisme, CPN, accouchements, post-natal, planification familiale, vaccination, laboratoire et hospitalisation.
 *
 * Chaque chiffre porte un code stable (ex. {@code CC_NOUV_1_4A_F}) : c'est lui qu'on fait correspondre aux éléments de
 * données DHIS2 du district pour l'export « dataValueSet ». Le responsable valide le mois : les chiffres sont alors figés.
 */
@Service
public class RapportService {
    static final ZoneId BAMAKO = ZoneId.of("Africa/Bamako");

    private final RapportMensuelRepository rapports;
    private final ParametresRapportRepository parametres;
    private final VaccinationService vaccination;
    private final StructureAccess structures;
    private final JournalService journal;
    private final ObjectMapper json;
    @PersistenceContext
    private EntityManager em;

    public RapportService(RapportMensuelRepository rapports, ParametresRapportRepository parametres, VaccinationService vaccination,
                          StructureAccess structures, JournalService journal, ObjectMapper json) {
        this.rapports = rapports;
        this.parametres = parametres;
        this.vaccination = vaccination;
        this.structures = structures;
        this.journal = journal;
        this.json = json;
    }

    // ================================================================ Modèle du rapport

    public record Cellule(String code, long valeur) {}
    public record Ligne(String libelle, List<Cellule> valeurs) {}
    public record Tableau(String titre, List<String> colonnes, List<Ligne> lignes, String note) {}
    public record Indicateur(String libelle, String valeur, String detail, String ton) {}
    public record Section(String cle, String titre, String icone, List<Indicateur> indicateurs, List<Tableau> tableaux) {}
    public record Rapport(String mois, String libelleMois, String structure, String district, Instant genereLe, String statut, Instant valideLe,
                          String validePar, String commentaire, Instant transmisLe, String transmisPar, List<Section> sections,
                          List<String> avertissements, int nombreDonnees) {}
    public record Resume(String mois, String statut, Instant valideLe, String validePar, Instant transmisLe) {}

    // ================================================================ Consultation

    @Transactional(readOnly = true)
    public Rapport rapport(YearMonth mois) {
        YearMonth m = mois == null ? YearMonth.now(BAMAKO).minusMonths(1) : mois;
        if (m.isAfter(YearMonth.now(BAMAKO))) throw erreur(HttpStatus.BAD_REQUEST, "Ce mois n'a pas encore commencé.");
        Optional<RapportMensuel> fige = rapports.findByMois(m.toString());
        if (fige.isPresent()) {
            try {
                Rapport r = json.readValue(fige.get().getContenu(), Rapport.class);
                RapportMensuel f = fige.get();
                return new Rapport(r.mois(), r.libelleMois(), r.structure(), r.district(), r.genereLe(), f.getTransmisLe() == null ? "VALIDE" : "TRANSMIS",
                    f.getValideLe(), f.getValidePar(), f.getCommentaire(), f.getTransmisLe(), f.getTransmisPar(), r.sections(), r.avertissements(), r.nombreDonnees());
            } catch (Exception illisible) {
                // instantané illisible : on recalcule, la validation reste visible
            }
        }
        return calculer(m);
    }

    @Transactional(readOnly = true)
    public List<Resume> historique() {
        Map<String, RapportMensuel> valides = new HashMap<>();
        rapports.findTop24ByOrderByMoisDesc().forEach(r -> valides.put(r.getMois(), r));
        List<Resume> liste = new ArrayList<>();
        YearMonth m = YearMonth.now(BAMAKO);
        for (int i = 0; i < 12; i++, m = m.minusMonths(1)) {
            RapportMensuel r = valides.get(m.toString());
            liste.add(r == null ? new Resume(m.toString(), i == 0 ? "EN_COURS" : "A_VALIDER", null, null, null)
                : new Resume(m.toString(), r.getTransmisLe() == null ? "VALIDE" : "TRANSMIS", r.getValideLe(), r.getValidePar(), r.getTransmisLe()));
        }
        return liste;
    }

    // ================================================================ Validation, transmission

    @Transactional
    public Rapport valider(YearMonth m, String commentaire, Utilisateur auteur) {
        if (!m.isBefore(YearMonth.now(BAMAKO))) throw erreur(HttpStatus.BAD_REQUEST, "On valide un mois terminé : attendez la fin du mois.");
        if (rapports.findByMois(m.toString()).isPresent()) throw erreur(HttpStatus.CONFLICT, "Ce rapport est déjà validé.");
        Rapport r = calculer(m);
        try {
            rapports.save(new RapportMensuel(m.toString(), json.writeValueAsString(r), JournalService.nom(auteur), texte(commentaire, 1000)));
        } catch (Exception e) {
            throw erreur(HttpStatus.INTERNAL_SERVER_ERROR, "Enregistrement du rapport impossible.");
        }
        journal.tracer("RAPPORT", (long) (m.getYear() * 100 + m.getMonthValue()), "RMA_VALIDE", "Rapport de " + libelle(m) + " validé");
        return rapport(m);
    }

    @Transactional
    public Rapport transmis(YearMonth m, Utilisateur auteur) {
        RapportMensuel r = rapports.findByMois(m.toString()).orElseThrow(() -> erreur(HttpStatus.BAD_REQUEST, "Validez d'abord le rapport."));
        r.setTransmisLe(Instant.now());
        r.setTransmisPar(JournalService.nom(auteur));
        journal.tracer("RAPPORT", (long) (m.getYear() * 100 + m.getMonthValue()), "RMA_TRANSMIS", "Rapport de " + libelle(m) + " transmis au district");
        return rapport(m);
    }

    @Transactional
    public Rapport rouvrir(YearMonth m, String motif) {
        String t = motif == null ? "" : motif.strip();
        if (t.length() < 10) throw erreur(HttpStatus.BAD_REQUEST, "Expliquez pourquoi le rapport est rouvert (10 caractères au moins).");
        RapportMensuel r = rapports.findByMois(m.toString()).orElseThrow(() -> erreur(HttpStatus.NOT_FOUND, "Rapport non validé."));
        rapports.delete(r);
        journal.tracer("RAPPORT", (long) (m.getYear() * 100 + m.getMonthValue()), "RMA_ROUVERT", "Rapport de " + libelle(m) + " rouvert : " + t);
        return calculer(m);
    }

    // ================================================================ Paramètres DHIS2 et exports

    public record Parametres(String orgUnit, String dataSet, Long populationAire, String district, Map<String, String> correspondances) {}
    private static final Pattern UID = Pattern.compile("[A-Za-z][A-Za-z0-9]{10}");

    @Transactional(readOnly = true)
    public Parametres parametres() {
        return parametres.findFirstByOrderByIdAsc().map(p -> new Parametres(p.getOrgUnit(), p.getDataSet(), p.getPopulationAire(), p.getDistrict(),
            new TreeMap<>(p.getCorrespondances()))).orElse(new Parametres(null, null, null, null, Map.of()));
    }

    @Transactional
    public Parametres enregistrer(Parametres s) {
        // Un envoi vide effacerait tout le paramétrage DHIS2.
        if (s == null || s.orgUnit() == null && s.dataSet() == null && s.populationAire() == null && s.district() == null && s.correspondances() == null)
            throw erreur(HttpStatus.BAD_REQUEST, "Aucun paramètre à enregistrer.");
        ParametresRapport p = parametres.findFirstByOrderByIdAsc().orElseGet(ParametresRapport::new);
        p.setOrgUnit(uid(s.orgUnit(), "Unité d'organisation"));
        p.setDataSet(uid(s.dataSet(), "Formulaire"));
        if (s.populationAire() != null && (s.populationAire() < 0 || s.populationAire() > 10_000_000)) throw erreur(HttpStatus.BAD_REQUEST, "Population invalide.");
        p.setPopulationAire(s.populationAire());
        p.setDistrict(texte(s.district(), 120));
        Map<String, String> c = new HashMap<>();
        if (s.correspondances() != null) for (var e : s.correspondances().entrySet()) {
            String v = e.getValue() == null ? "" : e.getValue().strip();
            if (v.isEmpty()) continue;
            String[] parts = v.split("\\.");
            if (parts.length > 2 || Arrays.stream(parts).anyMatch(x -> !UID.matcher(x).matches()))
                throw erreur(HttpStatus.BAD_REQUEST, "Identifiant DHIS2 invalide pour " + e.getKey() + " : 11 caractères, « élément » ou « élément.combinaison ».");
            if (e.getKey().length() > 60) throw erreur(HttpStatus.BAD_REQUEST, "Code d'indicateur trop long.");
            c.put(e.getKey(), v);
        }
        p.getCorrespondances().clear();
        p.getCorrespondances().putAll(c);
        parametres.save(p);
        return parametres();
    }

    @Transactional(readOnly = true)
    public String csv(YearMonth m) {
        Rapport r = rapport(m);
        StringBuilder sb = new StringBuilder("\uFEFFsection;tableau;ligne;colonne;code;valeur\n");
        for (Section s : r.sections()) for (Tableau t : s.tableaux()) for (Ligne l : t.lignes())
            for (int i = 0; i < l.valeurs().size(); i++) {
                Cellule c = l.valeurs().get(i);
                sb.append(String.join(";", csvCase(s.titre()), csvCase(t.titre()), csvCase(l.libelle()), csvCase(t.colonnes().get(i)), c.code(),
                    Long.toString(c.valeur()))).append('\n');
            }
        return sb.toString();
    }

    public record ValeurDhis2(String dataElement, String categoryOptionCombo, String value, String comment) {}
    public record DataValueSet(String dataSet, String completeDate, String period, String orgUnit, List<ValeurDhis2> dataValues, List<String> nonCorrespondus) {}

    @Transactional(readOnly = true)
    public DataValueSet dhis2(YearMonth m) {
        Parametres p = parametres();
        if (p.orgUnit() == null) throw erreur(HttpStatus.BAD_REQUEST, "Renseignez d'abord l'identifiant DHIS2 de votre structure (unité d'organisation).");
        Rapport r = rapport(m);
        List<ValeurDhis2> valeurs = new ArrayList<>();
        List<String> sans = new ArrayList<>();
        for (Section s : r.sections()) for (Tableau t : s.tableaux()) for (Ligne l : t.lignes()) for (Cellule c : l.valeurs()) {
            String cible = p.correspondances().get(c.code());
            if (cible == null) { sans.add(c.code()); continue; }
            String[] parts = cible.split("\\.");
            valeurs.add(new ValeurDhis2(parts[0], parts.length > 1 ? parts[1] : null, Long.toString(c.valeur()), null));
        }
        return new DataValueSet(p.dataSet(), r.valideLe() == null ? null : LocalDate.ofInstant(r.valideLe(), BAMAKO).toString(),
            String.format("%d%02d", m.getYear(), m.getMonthValue()), p.orgUnit(), valeurs, sans);
    }

    // ================================================================ Calcul

    private record Personne(LocalDate naissance, int age, String sexe) {
        long ageMois(LocalDate le) { return naissance != null ? ChronoUnit.MONTHS.between(naissance, le) : age * 12L; }
        boolean femme() { return sexe != null && (sexe.equalsIgnoreCase("Femme") || sexe.equalsIgnoreCase("F")); }
        boolean homme() { return sexe != null && (sexe.equalsIgnoreCase("Homme") || sexe.equalsIgnoreCase("M")); }
    }

    private static final String[][] TRANCHES = {{"0_11M", "0-11 mois"}, {"1_4A", "1-4 ans"}, {"5_14A", "5-14 ans"}, {"15_49A", "15-49 ans"}, {"50A", "50 ans et +"}};

    private static int tranche(long mois) { return mois < 12 ? 0 : mois < 60 ? 1 : mois < 180 ? 2 : mois < 600 ? 3 : 4; }

    Rapport calculer(YearMonth m) {
        Structure st = structures.current();
        Parametres p = parametres();
        Instant du = m.atDay(1).atStartOfDay(BAMAKO).toInstant(), au = m.plusMonths(1).atDay(1).atStartOfDay(BAMAKO).toInstant();
        List<Section> sections = new ArrayList<>();
        List<String> avertissements = new ArrayList<>();
        if (st.moduleActif(ModuleStructure.CONSULTATIONS)) {
            sections.add(consultations(m, du, au, p, avertissements));
            sections.add(affections(m, avertissements));
        }
        sections.add(paludisme(m, du, au, st));
        if (st.moduleActif(ModuleStructure.MATERNITE)) {
            sections.add(cpn(m));
            sections.add(accouchements(du, au));
            sections.add(postNatal(m));
            sections.add(planification(m));
        }
        sections.add(vaccinationSection(m, p));
        if (st.moduleActif(ModuleStructure.LABORATOIRE)) sections.add(laboratoire(du, au));
        if (st.moduleActif(ModuleStructure.HOSPITALISATION)) sections.add(hospitalisation(m, du, au));
        int n = sections.stream().mapToInt(s -> s.tableaux().stream().mapToInt(t -> t.lignes().stream().mapToInt(l -> l.valeurs().size()).sum()).sum()).sum();
        return new Rapport(m.toString(), libelle(m), st.getNom(), p.district(), Instant.now(), m.equals(YearMonth.now(BAMAKO)) ? "EN_COURS" : "BROUILLON",
            null, null, null, null, null, sections, avertissements, n);
    }

    private Map<Long, Personne> personnes(Collection<Long> ids) {
        Map<Long, Personne> r = new HashMap<>();
        if (ids.isEmpty()) return r;
        List<Long> liste = new ArrayList<>(new HashSet<>(ids));
        for (int i = 0; i < liste.size(); i += 900) {
            for (Object[] o : em.createQuery("select p.id, p.dateNaissance, p.age, p.sexe from Patient p where p.id in :ids", Object[].class)
                    .setParameter("ids", liste.subList(i, Math.min(liste.size(), i + 900))).getResultList())
                r.put((Long) o[0], new Personne((LocalDate) o[1], o[2] == null ? 0 : (Integer) o[2], (String) o[3]));
        }
        return r;
    }

    // ---------------------------------------------------------------- Consultations curatives

    private Section consultations(YearMonth m, Instant du, Instant au, Parametres p, List<String> avert) {
        Date debut = Date.from(du), fin = Date.from(au), debutAnnee = Date.from(m.withMonth(1).atDay(1).atStartOfDay(BAMAKO).toInstant());
        List<Object[]> visites = em.createQuery("select c.patient.id, c.dateCreation from Consultation c where c.patient is not null "
            + "and c.dateCreation >= :du and c.dateCreation < :au", Object[].class).setParameter("du", debut).setParameter("au", fin).getResultList();
        Map<Long, Date> premiere = new HashMap<>();
        for (Object[] o : em.createQuery("select c.patient.id, min(c.dateCreation) from Consultation c where c.patient is not null "
                + "and c.dateCreation >= :debut and c.dateCreation < :au group by c.patient.id", Object[].class)
                .setParameter("debut", debutAnnee).setParameter("au", fin).getResultList()) premiere.put((Long) o[0], (Date) o[1]);
        Map<Long, Personne> pers = personnes(visites.stream().map(o -> (Long) o[0]).toList());
        long[][] t = new long[TRANCHES.length + 1][4];
        int sansSexe = 0;
        for (Object[] o : visites) {
            Long id = (Long) o[0];
            Date le = (Date) o[1];
            Personne ps = pers.get(id);
            LocalDate jour = LocalDate.ofInstant(le.toInstant(), BAMAKO);
            int tr = ps == null ? TRANCHES.length : tranche(ps.ageMois(jour));
            boolean nouveau = le.equals(premiere.get(id));
            int col = (nouveau ? 0 : 2) + (ps != null && ps.femme() ? 1 : 0);
            if (ps == null || !ps.femme() && !ps.homme()) sansSexe++;
            t[tr][col]++;
        }
        if (sansSexe > 0) avert.add(sansSexe + " consultation(s) de patients sans sexe renseigné, comptées chez les hommes.");
        List<Ligne> lignes = new ArrayList<>();
        String[] cols = {"NOUV_", "NOUV_", "ANC_", "ANC_"};
        String[] sx = {"_M", "_F", "_M", "_F"};
        long[] tot = new long[5];
        for (int i = 0; i < TRANCHES.length; i++) {
            List<Cellule> c = new ArrayList<>();
            long somme = 0;
            for (int j = 0; j < 4; j++) { c.add(new Cellule("CC_" + cols[j] + TRANCHES[i][0] + sx[j], t[i][j])); somme += t[i][j]; tot[j] += t[i][j]; }
            c.add(new Cellule("CC_TOTAL_" + TRANCHES[i][0], somme));
            tot[4] += somme;
            lignes.add(new Ligne(TRANCHES[i][1], c));
        }
        long inconnus = Arrays.stream(t[TRANCHES.length]).sum();
        if (inconnus > 0) avert.add(inconnus + " consultation(s) sans âge connu, non réparties par tranche.");
        lignes.add(new Ligne("Total", List.of(new Cellule("CC_NOUV_TOTAL_M", tot[0]), new Cellule("CC_NOUV_TOTAL_F", tot[1]),
            new Cellule("CC_ANC_TOTAL_M", tot[2]), new Cellule("CC_ANC_TOTAL_F", tot[3]), new Cellule("CC_TOTAL", tot[4]))));
        long nouveaux = tot[0] + tot[1];
        List<Indicateur> ind = new ArrayList<>(List.of(
            new Indicateur("Consultations du mois", Long.toString(tot[4]), "toutes visites confondues", "info"),
            new Indicateur("Nouveaux consultants", Long.toString(nouveaux), "première consultation de l'année", "info")));
        if (p.populationAire() != null && p.populationAire() > 0) {
            // Taux d'utilisation annualisé des services curatifs : nouveaux consultants / population de l'aire, ramené à l'année.
            double taux = nouveaux * 12.0 / p.populationAire();
            ind.add(new Indicateur("Utilisation des services", String.format(Locale.FRANCE, "%.2f NC/hab/an", taux),
                "population de l'aire : " + p.populationAire(), taux < 0.3 ? "attention" : "info"));
        }
        return new Section("consultations", "Consultations curatives", "medical_services", ind,
            List.of(new Tableau("Consultations par âge et sexe", List.of("Nouveaux · H", "Nouveaux · F", "Anciens · H", "Anciens · F", "Total"), lignes,
                "Nouveau consultant : première consultation du patient dans l'année civile.")));
    }

    // ---------------------------------------------------------------- Affections (CIM-10)

    private record Groupe(String code, String libelle, Predicate<String> cim) {}

    private static Predicate<String> plage(String de, String a) {
        return c -> c != null && c.length() >= 3 && c.substring(0, 3).compareTo(de) >= 0 && c.substring(0, 3).compareTo(a) <= 0;
    }

    private static final List<Groupe> AFFECTIONS = List.of(
        new Groupe("PALU_GRAVE", "Paludisme grave", c -> c != null && (c.startsWith("B50.0") || c.startsWith("B50.8") || c.startsWith("B500") || c.startsWith("B508"))),
        new Groupe("PALU_SIMPLE", "Paludisme simple", plage("B50", "B54")),
        new Groupe("IRA", "Infections respiratoires aiguës", plage("J00", "J22")),
        new Groupe("DIARRHEE", "Diarrhées", plage("A00", "A09")),
        new Groupe("TYPHOIDE", "Fièvre typhoïde", c -> c != null && c.startsWith("A01")),
        new Groupe("MALNUTRITION", "Malnutrition", plage("E40", "E46")),
        new Groupe("ANEMIE", "Anémies", plage("D50", "D64")),
        new Groupe("IST", "Infections sexuellement transmissibles", plage("A50", "A64")),
        new Groupe("VIH", "VIH / sida", plage("B20", "B24")),
        new Groupe("TUBERCULOSE", "Tuberculose", plage("A15", "A19")),
        new Groupe("HTA", "Hypertension artérielle", plage("I10", "I15")),
        new Groupe("DIABETE", "Diabète", plage("E10", "E14")),
        new Groupe("PEAU", "Affections de la peau", plage("L00", "L99")),
        new Groupe("URINAIRE", "Infections urinaires", c -> c != null && (c.startsWith("N39.0") || c.startsWith("N390") || plage("N10", "N12").test(c) || c.startsWith("N30"))),
        new Groupe("TRAUMA", "Traumatismes et plaies", plage("S00", "T14")),
        new Groupe("ROUGEOLE", "Rougeole (à notifier)", c -> c != null && c.startsWith("B05")),
        new Groupe("MENINGITE", "Méningites (à notifier)", c -> c != null && (c.startsWith("A39") || plage("G00", "G03").test(c))));

    private Section affections(YearMonth m, List<String> avert) {
        List<Object[]> diags = em.createQuery("select d.patient.id, d.code, d.dateDiagnostic from Diagnostic d where d.annule = false "
            + "and d.dateDiagnostic between :du and :au", Object[].class).setParameter("du", m.atDay(1)).setParameter("au", m.atEndOfMonth()).getResultList();
        Map<Long, Personne> pers = personnes(diags.stream().map(o -> (Long) o[0]).toList());
        Map<String, Set<Long>[]> cas = new LinkedHashMap<>();
        for (Groupe g : AFFECTIONS) {
            @SuppressWarnings("unchecked") Set<Long>[] s = new Set[]{new HashSet<>(), new HashSet<>()};
            cas.put(g.code(), s);
        }
        Set<Long>[] autres = autresSets();
        for (Object[] o : diags) {
            String code = o[1] == null ? null : o[1].toString().toUpperCase(Locale.ROOT).strip();
            Personne ps = pers.get((Long) o[0]);
            int col = ps != null && ps.ageMois((LocalDate) o[2]) < 60 ? 0 : 1;
            Groupe g = AFFECTIONS.stream().filter(x -> x.cim().test(code)).findFirst().orElse(null);
            (g == null ? autres : cas.get(g.code()))[col].add((Long) o[0]);
        }
        List<Ligne> lignes = new ArrayList<>();
        for (Groupe g : AFFECTIONS) {
            Set<Long>[] s = cas.get(g.code());
            lignes.add(new Ligne(g.libelle(), List.of(new Cellule("AFF_" + g.code() + "_M5", s[0].size()), new Cellule("AFF_" + g.code() + "_P5", s[1].size()),
                new Cellule("AFF_" + g.code() + "_TOTAL", s[0].size() + s[1].size()))));
        }
        lignes.add(new Ligne("Autres affections", List.of(new Cellule("AFF_AUTRES_M5", autres[0].size()), new Cellule("AFF_AUTRES_P5", autres[1].size()),
            new Cellule("AFF_AUTRES_TOTAL", autres[0].size() + autres[1].size()))));
        long sansDiag = em.createQuery("select count(c) from Consultation c where c.dateCreation >= :du and c.dateCreation < :au and not exists "
                + "(select d from Diagnostic d where d.consultation = c and d.annule = false)", Long.class)
            .setParameter("du", Date.from(m.atDay(1).atStartOfDay(BAMAKO).toInstant()))
            .setParameter("au", Date.from(m.plusMonths(1).atDay(1).atStartOfDay(BAMAKO).toInstant())).getSingleResult();
        if (sansDiag > 0) avert.add(sansDiag + " consultation(s) sans diagnostic CIM-10 : elles manquent dans le tableau des affections.");
        long notifier = cas.get("ROUGEOLE")[0].size() + cas.get("ROUGEOLE")[1].size() + cas.get("MENINGITE")[0].size() + cas.get("MENINGITE")[1].size();
        List<Indicateur> ind = new ArrayList<>();
        if (notifier > 0) ind.add(new Indicateur("Maladies à déclaration obligatoire", Long.toString(notifier),
            "rougeole ou méningite : notifiez le district sans attendre la fin du mois", "urgent"));
        return new Section("affections", "Principales affections", "coronavirus", ind,
            List.of(new Tableau("Cas par affection (diagnostics CIM-10, un cas par patient)", List.of("Moins de 5 ans", "5 ans et +", "Total"), lignes, null)));
    }

    @SuppressWarnings("unchecked")
    private static Set<Long>[] autresSets() { return new Set[]{new HashSet<Long>(), new HashSet<Long>()}; }

    // ---------------------------------------------------------------- Paludisme

    private static final Pattern TEST_PALU = Pattern.compile("(?i).*(paludisme|palu|tdr|goutte epaisse|plasmodium|frottis sanguin|malaria).*");
    private static final Pattern POSITIF = Pattern.compile("(?i).*(positi|presence|\\+).*");

    private Section paludisme(YearMonth m, Instant du, Instant au, Structure st) {
        long[] tests = new long[2], positifs = new long[2];
        if (st.moduleActif(ModuleStructure.LABORATOIRE)) {
            List<Gestion.Clinique.Samake.Model.Analyse> analyses = em.createQuery("select a from Analyse a join fetch a.typeAnalyse t where a.etape = :v "
                    + "and a.termineLe >= :du and a.termineLe < :au", Gestion.Clinique.Samake.Model.Analyse.class)
                .setParameter("v", Gestion.Clinique.Samake.Model.Analyse.Etape.VALIDEE).setParameter("du", du).setParameter("au", au).getResultList();
            List<Gestion.Clinique.Samake.Model.Analyse> palu = analyses.stream().filter(a -> TEST_PALU.matcher(sansAccent(a.getTypeAnalyse().getNom())).matches()).toList();
            Map<Long, Personne> pers = personnes(palu.stream().map(a -> a.getConsultation() == null || a.getConsultation().getPatient() == null ? null
                : a.getConsultation().getPatient().getId()).filter(Objects::nonNull).toList());
            for (var a : palu) {
                Long pid = a.getConsultation() == null || a.getConsultation().getPatient() == null ? null : a.getConsultation().getPatient().getId();
                Personne ps = pid == null ? null : pers.get(pid);
                int col = ps != null && ps.ageMois(LocalDate.ofInstant(a.getTermineLe(), BAMAKO)) < 60 ? 0 : 1;
                tests[col]++;
                boolean pos = a.getMesures().stream().anyMatch(x -> {
                    String v = sansAccent(x.valeur());
                    if (v.matches("(?i).*(negati|absen).*")) return false;
                    if (POSITIF.matcher(v).matches()) return true;
                    try { return Double.parseDouble(v.replace(',', '.').replaceAll("[^0-9.]", "")) > 0
                        && x.classement() != null && x.classement() != Gestion.Clinique.Samake.Model.ReferenceLaboratoire.Classement.DANS_REFERENCE; }
                    catch (NumberFormatException e) { return false; }
                });
                if (pos) positifs[col]++;
            }
        }
        long[] tpi = new long[3];
        long moustiquaires = 0;
        if (st.moduleActif(ModuleStructure.MATERNITE)) {
            for (Object[] o : em.createQuery("select c.dosePaludisme, c.moustiquaire from ConsultationPrenatale c where c.annuleLe is null "
                    + "and c.faiteLe between :du and :au", Object[].class).setParameter("du", m.atDay(1)).setParameter("au", m.atEndOfMonth()).getResultList()) {
                Integer d = (Integer) o[0];
                if (d != null && d >= 1) tpi[Math.min(d, 3) - 1]++;
                if (Boolean.TRUE.equals(o[1])) moustiquaires++;
            }
        }
        List<Ligne> lignes = List.of(
            new Ligne("Tests réalisés (TDR, goutte épaisse)", List.of(new Cellule("PALU_TEST_M5", tests[0]), new Cellule("PALU_TEST_P5", tests[1]),
                new Cellule("PALU_TEST_TOTAL", tests[0] + tests[1]))),
            new Ligne("Tests positifs", List.of(new Cellule("PALU_POS_M5", positifs[0]), new Cellule("PALU_POS_P5", positifs[1]),
                new Cellule("PALU_POS_TOTAL", positifs[0] + positifs[1]))));
        List<Ligne> prevention = List.of(
            new Ligne("TPI 1 (SP) femmes enceintes", List.of(new Cellule("PALU_TPI1", tpi[0]))),
            new Ligne("TPI 2", List.of(new Cellule("PALU_TPI2", tpi[1]))),
            new Ligne("TPI 3 et +", List.of(new Cellule("PALU_TPI3", tpi[2]))),
            new Ligne("Moustiquaires imprégnées remises en CPN", List.of(new Cellule("PALU_MILD_CPN", moustiquaires))));
        long t = tests[0] + tests[1], pz = positifs[0] + positifs[1];
        List<Indicateur> ind = List.of(new Indicateur("Taux de positivité", t == 0 ? "—" : Math.round(pz * 1000.0 / t) / 10.0 + " %", pz + " positif(s) sur " + t, "info"));
        return new Section("paludisme", "Paludisme", "pest_control", ind, List.of(
            new Tableau("Diagnostic biologique", List.of("Moins de 5 ans", "5 ans et +", "Total"), lignes, "Analyses validées au laboratoire dont le nom évoque le paludisme."),
            new Tableau("Prévention chez la femme enceinte", List.of("Nombre"), prevention, null)));
    }

    // ---------------------------------------------------------------- Santé de la reproduction

    private Section cpn(YearMonth m) {
        List<Object[]> l = em.createQuery("select c.numero, c.ageGestationnel, c.doseTetanos, c.ferAcideFolique, c.grossesse.patient.id from ConsultationPrenatale c "
            + "where c.annuleLe is null and c.faiteLe between :du and :au", Object[].class).setParameter("du", m.atDay(1)).setParameter("au", m.atEndOfMonth()).getResultList();
        long cpn1 = 0, cpn1t1 = 0, cpn4 = 0, total = l.size(), fer = 0, adolescentes = 0;
        long[] td = new long[3];
        Map<Long, Personne> pers = personnes(l.stream().map(o -> (Long) o[4]).toList());
        for (Object[] o : l) {
            int numero = (Integer) o[0];
            if (numero == 1) {
                cpn1++;
                if ((Integer) o[1] > 0 && (Integer) o[1] < 13) cpn1t1++;
                Personne ps = pers.get((Long) o[4]);
                if (ps != null && ps.ageMois(m.atEndOfMonth()) < 240) adolescentes++;
            }
            if (numero == 4) cpn4++;
            Integer d = (Integer) o[2];
            if (d != null && d >= 1) td[Math.min(d, 3) - 1]++;
            if (Boolean.TRUE.equals(o[3])) fer++;
        }
        List<Ligne> lignes = List.of(
            new Ligne("CPN 1 (nouvelles inscrites)", List.of(new Cellule("CPN1", cpn1))),
            new Ligne("dont au 1er trimestre (avant 13 SA)", List.of(new Cellule("CPN1_T1", cpn1t1))),
            new Ligne("dont adolescentes (moins de 20 ans)", List.of(new Cellule("CPN1_ADO", adolescentes))),
            new Ligne("CPN 4", List.of(new Cellule("CPN4", cpn4))),
            new Ligne("Total des CPN", List.of(new Cellule("CPN_TOTAL", total))),
            new Ligne("Td 1", List.of(new Cellule("CPN_TD1", td[0]))),
            new Ligne("Td 2", List.of(new Cellule("CPN_TD2", td[1]))),
            new Ligne("Td 3 et +", List.of(new Cellule("CPN_TD3", td[2]))),
            new Ligne("Fer / acide folique remis", List.of(new Cellule("CPN_FAF", fer))));
        return new Section("cpn", "Consultations prénatales", "pregnant_woman",
            List.of(new Indicateur("CPN 1 précoces", cpn1 == 0 ? "—" : Math.round(cpn1t1 * 1000.0 / cpn1) / 10.0 + " %", "au 1er trimestre", "info")),
            List.of(new Tableau("Activités prénatales", List.of("Nombre"), lignes, null)));
    }

    private Section accouchements(Instant du, Instant au) {
        List<Object[]> acc = em.createQuery("select a.id, a.mode, a.partogramme, a.uterotonique, a.etatMere from Accouchement a "
            + "where a.survenuLe >= :du and a.survenuLe < :au", Object[].class).setParameter("du", du).setParameter("au", au).getResultList();
        long total = acc.size(), voieBasse = 0, instrum = 0, cesar = 0, parto = 0, gatpa = 0, decesMat = 0;
        for (Object[] o : acc) {
            String mode = String.valueOf(o[1]);
            if ("CESARIENNE".equals(mode)) cesar++;
            else if ("VENTOUSE".equals(mode) || "FORCEPS".equals(mode)) instrum++;
            else voieBasse++;
            if (Boolean.TRUE.equals(o[2])) parto++;
            if (o[3] != null && !"AUCUN".equals(String.valueOf(o[3]))) gatpa++;
            if ("DECEDEE".equals(String.valueOf(o[4]))) decesMat++;
        }
        List<Object[]> nn = em.createQuery("select n.issue, n.poids, n.reanimation from NouveauNe n where n.accouchement.survenuLe >= :du "
            + "and n.accouchement.survenuLe < :au", Object[].class).setParameter("du", du).setParameter("au", au).getResultList();
        long vivants = 0, mnFrais = 0, mnMacere = 0, faiblePoids = 0, decesNeo = 0, reanimes = 0;
        for (Object[] o : nn) {
            String issue = String.valueOf(o[0]);
            switch (issue) {
                case "VIVANT" -> vivants++;
                case "MORT_NE_FRAIS" -> mnFrais++;
                case "MORT_NE_MACERE" -> mnMacere++;
                case "DECEDE_NEONATAL" -> { vivants++; decesNeo++; }
                default -> { }
            }
            if (o[1] != null && (Integer) o[1] > 0 && (Integer) o[1] < 2500 && !issue.startsWith("MORT_NE")) faiblePoids++;
            if (Boolean.TRUE.equals(o[2])) reanimes++;
        }
        List<Ligne> lignes = List.of(
            new Ligne("Accouchements assistés", List.of(new Cellule("ACC_TOTAL", total))),
            new Ligne("dont voie basse", List.of(new Cellule("ACC_VB", voieBasse))),
            new Ligne("dont ventouse ou forceps", List.of(new Cellule("ACC_INSTRUMENTAL", instrum))),
            new Ligne("dont césariennes", List.of(new Cellule("ACC_CESARIENNE", cesar))),
            new Ligne("Partogramme utilisé", List.of(new Cellule("ACC_PARTOGRAMME", parto))),
            new Ligne("GATPA (utérotonique à la délivrance)", List.of(new Cellule("ACC_GATPA", gatpa))),
            new Ligne("Naissances vivantes", List.of(new Cellule("NAISS_VIVANTES", vivants))),
            new Ligne("Mort-nés frais", List.of(new Cellule("MORT_NES_FRAIS", mnFrais))),
            new Ligne("Mort-nés macérés", List.of(new Cellule("MORT_NES_MACERES", mnMacere))),
            new Ligne("Faible poids de naissance (< 2 500 g)", List.of(new Cellule("NAISS_FAIBLE_POIDS", faiblePoids))),
            new Ligne("Nouveau-nés réanimés", List.of(new Cellule("NN_REANIMES", reanimes))),
            new Ligne("Décès néonatals (en salle)", List.of(new Cellule("DECES_NEONATALS", decesNeo))),
            new Ligne("Décès maternels", List.of(new Cellule("DECES_MATERNELS", decesMat))));
        List<Indicateur> ind = new ArrayList<>();
        ind.add(new Indicateur("Taux de césarienne", total == 0 ? "—" : Math.round(cesar * 1000.0 / total) / 10.0 + " %", cesar + " sur " + total, "info"));
        ind.add(new Indicateur("Partogramme", total == 0 ? "—" : Math.round(parto * 1000.0 / total) / 10.0 + " %", "objectif : 100 %", parto < total ? "attention" : "info"));
        if (decesMat > 0) ind.add(new Indicateur("Décès maternels", Long.toString(decesMat), "à notifier et à auditer (revue des décès maternels)", "urgent"));
        return new Section("accouchements", "Accouchements et naissances", "child_friendly", ind, List.of(new Tableau("Salle de naissance", List.of("Nombre"), lignes, null)));
    }

    private Section postNatal(YearMonth m) {
        List<Integer> jours = em.createQuery("select c.joursApres from ConsultationPostnatale c where c.faiteLe between :du and :au", Integer.class)
            .setParameter("du", m.atDay(1)).setParameter("au", m.atEndOfMonth()).getResultList();
        long j2 = jours.stream().filter(j -> j != null && j <= 2).count(), j7 = jours.stream().filter(j -> j != null && j > 2 && j <= 7).count(),
            j42 = jours.stream().filter(j -> j != null && j > 7 && j <= 42).count();
        return new Section("postnatal", "Consultations post-natales", "family_restroom", List.of(), List.of(new Tableau("CPoN", List.of("Nombre"), List.of(
            new Ligne("Dans les 48 heures", List.of(new Cellule("CPON_48H", j2))),
            new Ligne("Du 3e au 7e jour", List.of(new Cellule("CPON_J3_J7", j7))),
            new Ligne("Du 8e au 42e jour", List.of(new Cellule("CPON_J8_J42", j42))),
            new Ligne("Total", List.of(new Cellule("CPON_TOTAL", jours.size())))), null)));
    }

    private static final Map<String, String> METHODES = new LinkedHashMap<>();
    static {
        METHODES.put("PILULE_COMBINEE", "Pilule");
        METHODES.put("INJECTABLE_SC", "Injectable");
        METHODES.put("DIU_CUIVRE", "DIU");
        METHODES.put("PRESERVATIF_MASCULIN", "Préservatif");
        METHODES.put("MAMA", "MAMA (allaitement)");
        METHODES.put("CONTRACEPTION_URGENCE", "Contraception d'urgence");
    }

    private Section planification(YearMonth m) {
        List<Object[]> l = em.createQuery("select c.type, c.methode from ConsultationPf c where c.annuleLe is null and c.faiteLe between :du and :au", Object[].class)
            .setParameter("du", m.atDay(1)).setParameter("au", m.atEndOfMonth()).getResultList();
        Map<String, long[]> parMethode = new LinkedHashMap<>();
        METHODES.keySet().forEach(k -> parMethode.put(k, new long[2]));
        for (Object[] o : l) {
            String methode = String.valueOf(o[1]);
            if (!parMethode.containsKey(methode)) {
                if ("AUCUNE".equals(methode) || "null".equals(methode)) continue;
                parMethode.put(methode, new long[2]);
            }
            parMethode.get(methode)["PREMIERE".equals(String.valueOf(o[0])) ? 0 : 1]++;
        }
        List<Ligne> lignes = new ArrayList<>();
        long n = 0, a = 0;
        for (var e : parMethode.entrySet()) {
            lignes.add(new Ligne(METHODES.getOrDefault(e.getKey(), e.getKey()), List.of(new Cellule("PF_NOUV_" + e.getKey(), e.getValue()[0]),
                new Cellule("PF_ANC_" + e.getKey(), e.getValue()[1]), new Cellule("PF_TOTAL_" + e.getKey(), e.getValue()[0] + e.getValue()[1]))));
            n += e.getValue()[0];
            a += e.getValue()[1];
        }
        lignes.add(new Ligne("Total", List.of(new Cellule("PF_NOUV_TOTAL", n), new Cellule("PF_ANC_TOTAL", a), new Cellule("PF_TOTAL", n + a))));
        return new Section("pf", "Planification familiale", "diversity_1", List.of(new Indicateur("Nouvelles utilisatrices", Long.toString(n), "première visite PF", "info")),
            List.of(new Tableau("Utilisatrices par méthode", List.of("Nouvelles", "Anciennes", "Total"), lignes, null)));
    }

    // ---------------------------------------------------------------- Vaccination

    private Section vaccinationSection(YearMonth m, Parametres p) {
        VaccinationService.TableauMois t = vaccination.tableau(m);
        List<Ligne> lignes = t.doses().stream().map(d -> new Ligne(d.libelle(), List.of(new Cellule("PEV_" + d.code() + "_0_11M", d.moins12Mois()),
            new Cellule("PEV_" + d.code() + "_12_23M", d.de12a23Mois()), new Cellule("PEV_" + d.code() + "_TOTAL", d.total())))).toList();
        List<Indicateur> ind = new ArrayList<>(List.of(
            new Indicateur("Enfants complètement vaccinés", Long.toString(t.completementVaccines()), "toutes les doses jusqu'à 9 mois", "info"),
            new Indicateur("Abandon Penta 1 → Penta 3", t.abandonPenta1Penta3() == null ? "—" : t.abandonPenta1Penta3() + " %", "objectif : moins de 10 %",
                t.abandonPenta1Penta3() != null && t.abandonPenta1Penta3() > 10 ? "attention" : "info"),
            new Indicateur("Abandon Penta 1 → RR 1", t.abandonPenta1RR1() == null ? "—" : t.abandonPenta1RR1() + " %", "objectif : moins de 10 %",
                t.abandonPenta1RR1() != null && t.abandonPenta1RR1() > 10 ? "attention" : "info")));
        if (p.populationAire() != null && p.populationAire() > 0) {
            // Cible mensuelle des 0-11 mois : 4 % de la population de l'aire (hypothèse habituelle du PEV), divisée par 12.
            double cible = p.populationAire() * 0.04 / 12;
            long penta3 = t.doses().stream().filter(d -> "PENTA3".equals(d.code())).mapToLong(LigneAntigene -> LigneAntigene.moins12Mois()).sum();
            ind.add(new Indicateur("Couverture Penta 3 du mois", Math.round(penta3 * 1000.0 / cible) / 10.0 + " %",
                "cible : " + Math.round(cible) + " enfants (4 % de la population / 12)", penta3 < cible * 0.9 ? "attention" : "info"));
        }
        List<Ligne> autres = List.of(
            new Ligne("Complètement vaccinés", List.of(new Cellule("PEV_ECV", t.completementVaccines()))),
            new Ligne("MAPI notifiées", List.of(new Cellule("PEV_MAPI", t.mapi()))),
            new Ligne("Doses en stratégie avancée ou mobile", List.of(new Cellule("PEV_AVANCEE", t.dosesAvancee()))));
        return new Section("pev", "Vaccination (PEV)", "vaccines", ind, List.of(
            new Tableau("Doses administrées par antigène", List.of("0-11 mois", "12-23 mois", "Total"), lignes, null),
            new Tableau("Suivi du programme", List.of("Nombre"), autres, null)));
    }

    // ---------------------------------------------------------------- Laboratoire et hospitalisation

    private Section laboratoire(Instant du, Instant au) {
        List<Object[]> l = em.createQuery("select coalesce(t.discipline, 'Autres'), count(a) from Analyse a join a.typeAnalyse t where a.etape = :v "
                + "and a.termineLe >= :du and a.termineLe < :au group by coalesce(t.discipline, 'Autres') order by count(a) desc", Object[].class)
            .setParameter("v", Gestion.Clinique.Samake.Model.Analyse.Etape.VALIDEE).setParameter("du", du).setParameter("au", au).getResultList();
        List<Ligne> lignes = new ArrayList<>();
        long total = 0;
        for (Object[] o : l) {
            String d = String.valueOf(o[0]);
            lignes.add(new Ligne(d, List.of(new Cellule("LABO_" + sansAccent(d).toUpperCase(Locale.ROOT).replaceAll("[^A-Z0-9]+", "_"), (Long) o[1]))));
            total += (Long) o[1];
        }
        lignes.add(new Ligne("Total", List.of(new Cellule("LABO_TOTAL", total))));
        return new Section("laboratoire", "Laboratoire", "biotech", List.of(), List.of(new Tableau("Examens validés par discipline", List.of("Nombre"), lignes, null)));
    }

    private Section hospitalisation(YearMonth m, Instant du, Instant au) {
        long admissions = em.createQuery("select count(s) from Sejour s where s.entreeLe >= :du and s.entreeLe < :au", Long.class)
            .setParameter("du", du).setParameter("au", au).getSingleResult();
        List<Object[]> sorties = em.createQuery("select s.modeSortie, s.entreeLe, s.sortieLe from Sejour s where s.sortieLe >= :du and s.sortieLe < :au", Object[].class)
            .setParameter("du", du).setParameter("au", au).getResultList();
        long deces = sorties.stream().filter(o -> "DECES".equals(String.valueOf(o[0]))).count();
        long transferts = sorties.stream().filter(o -> "TRANSFERT_EXTERNE".equals(String.valueOf(o[0]))).count();
        // Journées d'hospitalisation : chaque jour du mois passé dans un lit par les séjours qui chevauchent le mois.
        long journees = 0;
        for (Object[] o : em.createQuery("select s.entreeLe, s.sortieLe from Sejour s where s.entreeLe < :au and (s.sortieLe is null or s.sortieLe >= :du)", Object[].class)
                .setParameter("du", du).setParameter("au", au).getResultList()) {
            Instant debut = ((Instant) o[0]).isBefore(du) ? du : (Instant) o[0];
            Instant fin = o[1] == null || ((Instant) o[1]).isAfter(au) ? (Instant.now().isBefore(au) ? Instant.now() : au) : (Instant) o[1];
            if (fin.isAfter(debut)) journees += Math.max(1, Math.round(Duration.between(debut, fin).toHours() / 24.0));
        }
        long lits = em.createQuery("select count(l) from Lit l", Long.class).getSingleResult();
        double dms = sorties.isEmpty() ? 0 : sorties.stream().mapToDouble(o -> Duration.between((Instant) o[1], (Instant) o[2]).toHours() / 24.0).average().orElse(0);
        List<Indicateur> ind = new ArrayList<>();
        if (lits > 0) {
            long joursMois = m.lengthOfMonth();
            ind.add(new Indicateur("Taux d'occupation des lits", Math.round(journees * 1000.0 / (lits * joursMois)) / 10.0 + " %", lits + " lit(s)", "info"));
        }
        ind.add(new Indicateur("Durée moyenne de séjour", sorties.isEmpty() ? "—" : String.format(Locale.FRANCE, "%.1f jour(s)", dms), "séjours terminés ce mois", "info"));
        return new Section("hospitalisation", "Hospitalisation", "bed", ind, List.of(new Tableau("Mouvements des malades", List.of("Nombre"), List.of(
            new Ligne("Admissions", List.of(new Cellule("HOSP_ADMISSIONS", admissions))),
            new Ligne("Sorties", List.of(new Cellule("HOSP_SORTIES", sorties.size()))),
            new Ligne("dont transferts / références", List.of(new Cellule("HOSP_TRANSFERTS", transferts))),
            new Ligne("dont décès", List.of(new Cellule("HOSP_DECES", deces))),
            new Ligne("Journées d'hospitalisation", List.of(new Cellule("HOSP_JOURNEES", journees)))), null)));
    }

    // ================================================================ Outils

    static String libelle(YearMonth m) {
        String nom = m.getMonth().getDisplayName(java.time.format.TextStyle.FULL, Locale.FRENCH);
        return Character.toUpperCase(nom.charAt(0)) + nom.substring(1) + " " + m.getYear();
    }

    private static String uid(String v, String champ) {
        if (v == null || v.isBlank()) return null;
        String t = v.strip();
        if (!UID.matcher(t).matches()) throw erreur(HttpStatus.BAD_REQUEST, champ + " : un identifiant DHIS2 a 11 caractères (lettres et chiffres).");
        return t;
    }

    private static String csvCase(String s) {
        String t = s == null ? "" : s;
        return t.contains(";") || t.contains("\"") || t.contains("\n") ? "\"" + t.replace("\"", "\"\"") + "\"" : t;
    }

    private static String sansAccent(String s) {
        return s == null ? "" : Normalizer.normalize(s, Normalizer.Form.NFD).replaceAll("\\p{M}", "").toLowerCase(Locale.ROOT);
    }

    private static String texte(String s, int max) {
        if (s == null || s.isBlank()) return null;
        String t = s.strip();
        return t.length() > max ? t.substring(0, max) : t;
    }

    private static ResponseStatusException erreur(HttpStatus statut, String message) { return new ResponseStatusException(statut, message); }
}
