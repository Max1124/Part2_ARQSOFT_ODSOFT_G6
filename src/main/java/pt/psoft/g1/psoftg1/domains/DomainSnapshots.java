package pt.psoft.g1.psoftg1.domains;

import com.fasterxml.jackson.databind.*;
import com.fasterxml.jackson.databind.node.ObjectNode;
import jakarta.persistence.EntityManager;
import java.sql.Date;
import java.util.*;
import org.springframework.context.annotation.Profile;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;
import org.springframework.util.SerializationUtils;
import pt.psoft.g1.psoftg1.authormanagement.model.Author;
import pt.psoft.g1.psoftg1.bookmanagement.model.Book;
import pt.psoft.g1.psoftg1.genremanagement.model.Genre;
import pt.psoft.g1.psoftg1.lendingmanagement.model.*;
import pt.psoft.g1.psoftg1.readermanagement.model.ReaderDetails;
import pt.psoft.g1.psoftg1.usermanagement.model.*;

/** Anti-corruption adapter from v1 event fields to the existing local JPA read models. */
@Component @Profile("domains")
public class DomainSnapshots {
    public record Mapping(String owner, String table, String key, String columns) {}
    private static final Map<String, Mapping> MAPPINGS = Map.of(
        "author", new Mapping("authors", "author", "author_number", "author_number,version,name,bio"),
        "genre", new Mapping("genres", "genre", "pk", "pk,genre"),
        "book", new Mapping("books", "book", "pk", "pk,isbn,title,description,version,genre_pk"),
        "user", new Mapping("users", "t_user", "user_id", "user_id,dtype,version,username,name,enabled"),
        "reader", new Mapping("readers", "reader_details", "pk", "pk,reader_user_id,reader_number,birth_date,phone_number,gdpr_consent,marketing_consent,third_party_sharing_consent,notification_webhook_url,version"),
        "lending", new Mapping("lending", "lending", "pk", "pk,lending_number,book_pk,reader_details_pk,start_date,limit_date,returned_date,commentary,renewals,fine_value_per_day_in_cents,version"),
        "fine", new Mapping("lending", "fine", "pk", "pk,lending_pk,cents_value,fine_value_per_day_in_cents"));
    private final JdbcTemplate db;
    private final ObjectMapper json;
    private final EntityManager entities;
    public DomainSnapshots(JdbcTemplate db, ObjectMapper json, EntityManager entities) {
        this.db = db; this.json = json; this.entities = entities;
    }
    public Mapping mapping(String kind) {
        var mapping = MAPPINGS.get(kind);
        if (mapping == null) throw new IllegalArgumentException("Unsupported event kind");
        return mapping;
    }
    public void validate(DomainEvent event) {
        if (event == null || event.schemaVersion() != 1 || event.eventId() == null
                || event.revision() < 1 || event.aggregateId() < 1 || event.data() == null || !event.data().isObject()) {
            throw new IllegalArgumentException("Invalid domain event envelope");
        }
        var mapping = mapping(event.kind());
        if (!mapping.owner().equals(event.owner())) throw new IllegalArgumentException("Wrong event owner");
        if (event.deleted()) return;
        var data = event.data();
        if (data.has("password") || data.path(mapping.key()).asLong() != event.aggregateId()) {
            throw new IllegalArgumentException("Invalid public identity fields");
        }
        var nullable = Set.of("description", "returned_date", "commentary", "notification_webhook_url");
        for (String column : mapping.columns().split(",")) {
            if (!data.has(column) || data.get(column).isContainerNode()
                    || data.get(column).isNull() && !nullable.contains(column)) {
                throw new IllegalArgumentException("Invalid snapshot field: " + column);
            }
        }
        if (event.kind().equals("book")) validateArray(data, "authors", true);
        if (event.kind().equals("reader")) {
            validateArray(data, "interests", true);
            validateArray(data, "channels", false);
        }
        if (event.kind().equals("user")) {
            validateArray(data, "roles", false);
            for (var role : data.path("roles")) {
                if (!Set.of(Role.ADMIN, Role.LIBRARIAN, Role.READER).contains(role.asText())) throw new IllegalArgumentException("Invalid role");
            }
        }
    }
    private void validateArray(JsonNode data, String field, boolean identifiers) {
        if (!data.path(field).isArray()) throw new IllegalArgumentException("Invalid list: " + field);
        for (var value : data.path(field)) {
            if (identifiers && (!value.isIntegralNumber() || value.asLong() < 1)
                    || !identifiers && !value.isTextual()) throw new IllegalArgumentException("Invalid list entry");
        }
    }
    public String kind(Object entity) {
        if (entity instanceof Author) return "author";
        if (entity instanceof Genre) return "genre";
        if (entity instanceof Book) return "book";
        if (entity instanceof User) return "user";
        if (entity instanceof ReaderDetails) return "reader";
        if (entity instanceof Lending) return "lending";
        if (entity instanceof Fine) return "fine";
        throw new IllegalArgumentException("Unsupported aggregate");
    }
    public long id(Object entity) { return ((Number) entities.getEntityManagerFactory().getPersistenceUnitUtil().getIdentifier(entity)).longValue(); }
    public ObjectNode read(String kind, long id) {
        var mapping = mapping(kind);
        Map<String, Object> values = new LinkedHashMap<>();
        db.queryForMap("select " + mapping.columns() + " from " + mapping.table() + " where " + mapping.key() + "=?", id)
                .forEach((key, value) -> values.put(key.toLowerCase(Locale.ROOT), value instanceof Date ? value.toString() : value));
        ObjectNode data = json.valueToTree(values);
        if (kind.equals("user")) {
            data.set("roles", json.valueToTree(entities.find(User.class, id).getAuthorities().stream().map(Role::getAuthority).toList()));
        }
        if (kind.equals("book")) data.set("authors", json.valueToTree(db.queryForList("select authors_author_number from book_authors where book_pk=?", Long.class, id)));
        if (kind.equals("reader")) {
            data.set("interests", json.valueToTree(db.queryForList("select interest_list_pk from reader_details_interest_list where reader_details_pk=?", Long.class, id)));
            data.set("channels", json.valueToTree(db.queryForList("select channel from reader_notification_channels where reader_details_pk=?", String.class, id)));
        }
        return (ObjectNode) data;
    }
    public boolean exists(String table, String key, long id) {
        return db.queryForObject("select count(*) from " + table + " where " + key + "=?", Long.class, id) > 0;
    }
    private boolean dependenciesPresent(String kind, JsonNode data) {
        return switch (kind) {
            case "book" -> exists("genre", "pk", data.path("genre_pk").asLong())
                    && allExist(data.path("authors"), "author", "author_number");
            case "reader" -> exists("t_user", "user_id", data.path("reader_user_id").asLong())
                    && allExist(data.path("interests"), "genre", "pk");
            case "lending" -> exists("book", "pk", data.path("book_pk").asLong())
                    && exists("reader_details", "pk", data.path("reader_details_pk").asLong());
            case "fine" -> exists("lending", "pk", data.path("lending_pk").asLong());
            default -> true;
        };
    }
    private boolean allExist(JsonNode ids, String table, String key) {
        for (var id : ids) if (!exists(table, key, id.asLong())) return false;
        return true;
    }
    public boolean apply(DomainEvent event) {
        var mapping = mapping(event.kind());
        if (!mapping.owner().equals(event.owner())) throw new IllegalArgumentException("Wrong event owner");
        if (event.deleted()) {
            db.update("delete from " + mapping.table() + " where " + mapping.key() + "=?", event.aggregateId());
            return true;
        }
        var data = event.data();
        if (event.kind().equals("user")) {
            var localVersion = db.queryForList("select version from t_user where user_id=?", Long.class, event.aggregateId());
            if (!localVersion.isEmpty() && localVersion.get(0) > data.path("version").asLong()) return true;
        }
        if (!dependenciesPresent(event.kind(), data)) return false;
        List<String> columns = new ArrayList<>(List.of(mapping.columns().split(",")));
        List<Object> values = new ArrayList<>();
        for (String column : columns) {
            JsonNode value = data.get(column);
            if (value == null) throw new IllegalArgumentException("Missing snapshot field: " + column);
            values.add(json.convertValue(value, Object.class));
        }
        if (event.kind().equals("user")) {
            columns.addAll(List.of("password", "created_at", "modified_at", "created_by", "modified_by"));
            values.addAll(List.of("CREDENTIALS_OWNED_BY_USERS_SERVICE", java.time.LocalDateTime.now(), java.time.LocalDateTime.now(), "replication", "replication"));
        }
        db.update("merge into " + mapping.table() + " (" + String.join(",", columns) + ") key(" + mapping.key() + ") values ("
                + String.join(",", Collections.nCopies(columns.size(), "?")) + ")", values.toArray());
        if (event.kind().equals("user")) {
            db.update("delete from user_authorities where user_user_id=?", event.aggregateId());
            for (var role : data.path("roles")) {
                if (!Set.of(Role.ADMIN, Role.LIBRARIAN, Role.READER).contains(role.asText())) throw new IllegalArgumentException("Unknown role");
                db.update("insert into user_authorities(user_user_id,authorities) values(?,?)", event.aggregateId(), SerializationUtils.serialize(new Role(role.asText())));
            }
        }
        if (event.kind().equals("book")) replaceIds("book_authors", "book_pk", "authors_author_number", event.aggregateId(), data.path("authors"));
        if (event.kind().equals("book")) {
            db.update("delete from genre_reference where owner='books' and aggregate_key=? and source_version<=? and genre_id<>?",
                    data.path("isbn").asText(), data.path("version").asLong(), data.path("genre_pk").asLong());
        }
        if (event.kind().equals("reader")) {
            replaceIds("reader_details_interest_list", "reader_details_pk", "interest_list_pk", event.aggregateId(), data.path("interests"));
            db.update("delete from reader_notification_channels where reader_details_pk=?", event.aggregateId());
            for (var channel : data.path("channels")) db.update("insert into reader_notification_channels(reader_details_pk,channel) values(?,?)", event.aggregateId(), channel.asText());
            var retained = new HashSet<Long>();
            for (var id : data.path("interests")) retained.add(id.asLong());
            for (var reference : db.queryForList("select id,genre_id from genre_reference where owner='readers' and aggregate_key=? and source_version<=?",
                    data.path("reader_number").asText(), data.path("version").asLong())) {
                if (!retained.contains(((Number) reference.get("GENRE_ID")).longValue())) db.update("delete from genre_reference where id=?", reference.get("ID"));
            }
        }
        return true;
    }
    private void replaceIds(String table, String ownerKey, String childKey, long id, JsonNode children) {
        db.update("delete from " + table + " where " + ownerKey + "=?", id);
        for (var child : children) db.update("insert into " + table + "(" + ownerKey + "," + childKey + ") values(?,?)", id, child.asLong());
    }
}
