package com.alex.recommender.advisor.rag;

import lombok.Builder;
import lombok.Getter;
import org.springframework.ai.chat.client.ChatClientRequest;
import org.springframework.ai.chat.client.ChatClientResponse;
import org.springframework.ai.chat.client.advisor.api.AdvisorChain;
import org.springframework.ai.chat.client.advisor.api.BaseAdvisor;
import org.springframework.ai.chat.prompt.PromptTemplate;
import org.springframework.ai.document.Document;
import org.springframework.ai.vectorstore.SearchRequest;
import org.springframework.ai.vectorstore.VectorStore;

import java.util.Arrays;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;

import static com.alex.recommender.advisor.ExpansionQueryAdvisor.ENRICHED_QUESTION;

@Builder
public class RagAdvisor implements BaseAdvisor {

    @Builder.Default
    private static final PromptTemplate template = PromptTemplate.builder().template("""
            CONTEXT:
            {context}
            
            QUESTION:
            {question}
            """).build();

    @Getter
    private int order;

    @Builder.Default
    private int multiplyModifier = 2;

    private static final int MAX_EXPANDED_QUERIES = 8;
    private static final int RRF_K = 60;

    private VectorStore vectorStore;

    @Builder.Default
    private SearchRequest searchRequest = SearchRequest.builder().topK(5).similarityThreshold(0.6).build();

    public static RagAdvisorBuilder builder(VectorStore vectorStore) {
        return new RagAdvisorBuilder().vectorStore(vectorStore);
    }

    @Override
    public ChatClientRequest before(ChatClientRequest chatClientRequest, AdvisorChain advisorChain) {
        String originalUserQuestion = chatClientRequest.prompt().getUserMessage().getText();
        String queryToRag = chatClientRequest.context().getOrDefault(ENRICHED_QUESTION, originalUserQuestion).toString();

        List<String> queries = splitQueries(queryToRag);
        List<Document> documents = retrieveWithRrf(queries);

        BM25RerankEngine reRankEngine = BM25RerankEngine.builder().build();

        documents = reRankEngine.rerank(documents, queryToRag, searchRequest.getTopK());

        if (documents == null || documents.isEmpty()) {
            return chatClientRequest.mutate().context("CONTEXT","IT'S EMPTY HERE – no documents were found.").build();
        }
        String llmContext = documents.stream().map(Document::getText).collect(Collectors.joining(System.lineSeparator()));

        String finalUserPrompt = template.render(
                Map.of("context", llmContext,
                        "question", originalUserQuestion)
        );
        return chatClientRequest.mutate().prompt(chatClientRequest.prompt().augmentUserMessage(finalUserPrompt)).build();
    }

    @Override
    public ChatClientResponse after(ChatClientResponse chatClientResponse, AdvisorChain advisorChain) {
        return chatClientResponse;
    }

    static List<String> splitQueries(String queryToRag) {
        List<String> queries = Arrays.stream(queryToRag.split("\\r?\\n"))
                .map(line -> line.replaceFirst("^\\s*\\d+\\.\\s*", "").trim())
                .filter(line -> !line.isEmpty())
                .distinct()
                .limit(MAX_EXPANDED_QUERIES)
                .collect(Collectors.toList());
        if (queries.isEmpty()) {
            queries.add(queryToRag.trim());
        }
        return queries;
    }

    private List<Document> retrieveWithRrf(List<String> queries) {
        int candidatePoolSize = searchRequest.getTopK() * multiplyModifier;
        Map<String, Double> fusedScores = new HashMap<>();
        Map<String, Document> documentsById = new LinkedHashMap<>();

        for (String query : queries) {
            var searchQuery = SearchRequest.from(searchRequest).query(query)
                    .topK(candidatePoolSize);
            List<Document> found = vectorStore.similaritySearch(searchQuery.build());
            if (found == null) {
                continue;
            }
            for (int rank = 0; rank < found.size(); rank++) {
                Document document = found.get(rank);
                fusedScores.merge(document.getId(), 1.0 / (RRF_K + rank + 1), Double::sum);
                documentsById.putIfAbsent(document.getId(), document);
            }
        }

        return fusedScores.entrySet().stream()
                .sorted(Map.Entry.<String, Double>comparingByValue().reversed())
                .limit(candidatePoolSize)
                .map(entry -> documentsById.get(entry.getKey()))
                .collect(Collectors.toList());
    }
}
