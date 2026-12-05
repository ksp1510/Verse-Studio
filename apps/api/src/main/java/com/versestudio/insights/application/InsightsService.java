package com.versestudio.insights.application;

import com.versestudio.collections.domain.Collection;
import com.versestudio.insights.application.Library.CollectionFact;
import com.versestudio.insights.application.Library.PoemFact;
import com.versestudio.poems.domain.Poem;
import com.versestudio.poems.domain.PoemStatus;
import com.versestudio.publishing.infrastructure.PostRepository;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneId;
import java.util.Date;
import java.util.List;
import java.util.Objects;
import java.util.Set;
import java.util.stream.Collectors;
import org.bson.Document;
import org.springframework.data.mongodb.core.MongoTemplate;
import org.springframework.data.mongodb.core.query.Criteria;
import org.springframework.data.mongodb.core.query.Query;
import org.springframework.stereotype.Service;

/** Loads the writer's library without poem text and computes insights (ADR 0010 §2). Nothing is stored. */
@Service
public class InsightsService {

    private final MongoTemplate mongo;
    private final PostRepository posts;
    private final Clock clock;

    public InsightsService(MongoTemplate mongo, PostRepository posts, Clock clock) {
        this.mongo = mongo;
        this.posts = posts;
        this.clock = clock;
    }

    public Insights insights(String userId, ZoneId zone) {
        return calculator(userId, zone).compute();
    }

    InsightsCalculator calculator(String userId, ZoneId zone) {
        return new InsightsCalculator(library(userId), Instant.now(clock), zone);
    }

    /** Older or imported poems may lack a field: a missing language is "und" (undetermined), and so on. */
    static PoemFact fact(Poem p) {
        String language = p.getLanguage() == null || p.getLanguage().isBlank() ? "und" : p.getLanguage();
        Instant written = p.getWrittenAt() != null ? p.getWrittenAt() : p.getCreatedAt();
        return new PoemFact(p.getId(), p.getTitle() == null ? "" : p.getTitle(),
                p.getStatus() == null ? PoemStatus.DRAFT : p.getStatus(), language,
                p.getTags() == null ? List.of() : p.getTags(), p.getWordCount(), written,
                p.getUpdatedAt() != null ? p.getUpdatedAt() : written, p.isAiExcluded());
    }

        Library library(String userId) {
        Query poemQuery = Query.query(Criteria.where("userId").is(userId).and("deletedAt").is(null));
        poemQuery.fields().exclude("body");
        List<PoemFact> poems = mongo.find(poemQuery, Poem.class).stream()
                .map(InsightsService::fact)
                .filter(p -> p.writtenAt() != null)
                .toList();
        Set<String> ids = poems.stream().map(PoemFact::id).collect(Collectors.toSet());

        Query versionQuery = Query.query(Criteria.where("userId").is(userId));
        versionQuery.fields().include("poemId").include("createdAt");
        List<Instant> versionTimes = mongo.find(versionQuery, Document.class, "poem_versions").stream()
                .filter(d -> ids.contains(d.getString("poemId")))
                .map(d -> d.get("createdAt", Date.class))
                .filter(Objects::nonNull)
                .map(Date::toInstant)
                .toList();

        List<CollectionFact> collections = mongo.find(Query.query(Criteria.where("userId").is(userId)), Collection.class)
                .stream()
                .map(c -> new CollectionFact(c.getId(), c.getTitle(),
                        c.getSections() == null ? List.of() : c.getSections().stream()
                                .flatMap(s -> s.poemIds() == null ? java.util.stream.Stream.<String>empty() : s.poemIds().stream())
                                .toList(),
                        c.getCreatedAt() != null ? c.getCreatedAt() : Instant.EPOCH))
                .toList();

        return new Library(poems, versionTimes, collections, posts.findByUserIdOrderByUpdatedAtDesc(userId));
    }
}
