package Gestion.Clinique.Samake.Numerotation;

import org.springframework.beans.factory.ObjectProvider;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import tools.jackson.core.JsonGenerator;
import tools.jackson.databind.BeanDescription;
import tools.jackson.databind.JacksonModule;
import tools.jackson.databind.SerializationConfig;
import tools.jackson.databind.SerializationContext;
import tools.jackson.databind.module.SimpleModule;
import tools.jackson.databind.ser.BeanPropertyWriter;
import tools.jackson.databind.ser.ValueSerializerModifier;

import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.stream.Collectors;

/**
 * Les écrans reçoivent, à côté de chaque identifiant, ce qu'il faut montrer : {@code ticketId} → {@code ticketNumero},
 * {@code auteurId} → {@code auteurAffiche}, et {@code id} marqué {@link Numerote} → {@code numero}.
 */
@Configuration
public class NumerosJson {
    private static final Map<String, GenreNumero> LIENS = Map.of("ticketId", GenreNumero.TICKET,
            "consultationId", GenreNumero.CONSULTATION, "analyseId", GenreNumero.ANALYSE, "sejourId", GenreNumero.SEJOUR);
    private static final Set<String> COMPTES = Set.of("auteurId", "caissierId", "validateurId");

    @Bean
    JacksonModule numerosDesStructures(ObjectProvider<Numeros> numeros) {
        return new SimpleModule("numeros-des-structures").setSerializerModifier(new ValueSerializerModifier() {
            @Override
            public List<BeanPropertyWriter> changeProperties(SerializationConfig config, BeanDescription.Supplier description,
                                                             List<BeanPropertyWriter> proprietes) {
                String classe = description.getBeanClass().getName();
                // Les factures de Keneyaso aux structures ont leur propre série : rien à traduire là.
                if (!classe.startsWith("Gestion.Clinique.Samake.") || classe.contains(".Abonnement.")) return proprietes;
                BeanPropertyWriter source = proprietes.stream().filter(p -> p.getName().equals("source")).findFirst().orElse(null);
                Set<String> presentes = proprietes.stream().map(BeanPropertyWriter::getName).collect(Collectors.toSet());
                proprietes.replaceAll(p -> {
                    String nom = p.getName();
                    Numerote marque = p.getAnnotation(Numerote.class);
                    GenreNumero genre = marque != null ? marque.value() : LIENS.get(nom);
                    String base = nom.endsWith("Id") ? nom.substring(0, nom.length() - 2) : "";
                    String ajout = marque != null ? "numero" : genre != null ? base + "Numero" : COMPTES.contains(nom) ? base + "Affiche" : null;
                    if (nom.equals("sourceId") && source != null) return new AvecNumero(p, "sourceNumero", null, source, numeros);
                    if (p.getAnnotation(NumeroteSelonSource.class) != null) return new AvecNumero(p, "numero", null, source, numeros);
                    return ajout == null || presentes.contains(ajout) ? p : new AvecNumero(p, ajout, genre, null, numeros);
                });
                return proprietes;
            }
        });
    }

    private static final class AvecNumero extends BeanPropertyWriter {
        private final transient ObjectProvider<Numeros> numeros;
        private final String ajout;
        private final GenreNumero genre;
        /** Propriété qui dit de quel document parle {@code sourceId}. */
        private final BeanPropertyWriter source;

        AvecNumero(BeanPropertyWriter origine, String ajout, GenreNumero genre, BeanPropertyWriter source, ObjectProvider<Numeros> numeros) {
            super(origine);
            this.source = source;
            this.ajout = ajout;
            this.genre = genre;
            this.numeros = numeros;
        }

        @Override
        public void serializeAsProperty(Object vue, JsonGenerator json, SerializationContext contexte) throws Exception {
            super.serializeAsProperty(vue, json, contexte);
            if (!(get(vue) instanceof Number id)) return;
            Object valeur = source != null ? numeros.getObject().source(String.valueOf(source.get(vue)), id) : genre == null ? numeros.getObject().compte(id) : numeros.getObject().numero(genre, id);
            if (valeur instanceof Long numero) json.writeNumberProperty(ajout, numero);
            else if (valeur instanceof String nom && !nom.isBlank()) json.writeStringProperty(ajout, nom);
        }
    }
}
