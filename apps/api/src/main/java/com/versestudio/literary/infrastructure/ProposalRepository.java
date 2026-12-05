package com.versestudio.literary.infrastructure;

import com.versestudio.literary.domain.Proposal;
import java.util.Collection;
import java.util.List;
import java.util.Optional;
import org.springframework.data.mongodb.repository.MongoRepository;

public interface ProposalRepository extends MongoRepository<Proposal, String> {

    Optional<Proposal> findByIdAndUserId(String id, String userId);

    List<Proposal> findByUserIdAndConversationIdAndStatusInOrderByCreatedAtDesc(String userId, String conversationId,
                                                                                Collection<Proposal.Status> statuses);

    List<Proposal> findByUserIdAndConversationIdAndPoemIdAndKindAndStatus(String userId, String conversationId,
                                                                          String poemId, Proposal.Kind kind,
                                                                          Proposal.Status status);

    void deleteByUserIdAndConversationId(String userId, String conversationId);
}
