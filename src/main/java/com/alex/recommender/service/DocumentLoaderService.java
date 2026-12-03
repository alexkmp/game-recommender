package com.alex.recommender.service;

import com.alex.recommender.model.LoadedDocument;
import com.alex.recommender.repository.LoadedDocumentRepository;
import lombok.RequiredArgsConstructor;
import lombok.SneakyThrows;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.ai.document.Document;
import org.springframework.ai.reader.tika.TikaDocumentReader;
import org.springframework.ai.vectorstore.VectorStore;
import org.springframework.boot.CommandLineRunner;
import org.springframework.core.io.Resource;
import org.springframework.core.io.support.ResourcePatternResolver;
import org.springframework.data.util.Pair;
import org.springframework.stereotype.Service;
import org.springframework.util.DigestUtils;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

@Service
@RequiredArgsConstructor
public class DocumentLoaderService implements CommandLineRunner {

    private final LoadedDocumentRepository documentRepository;

    private final ResourcePatternResolver resolver;

    private final VectorStore vectorStore;

    private Logger log = LoggerFactory.getLogger(DocumentLoaderService.class);

    @SneakyThrows
    public void loadDocument() {
        List<Resource> resources = Arrays.stream(resolver.getResources("classpath:/knowledgebase/**/*.txt")).toList();
        resources.stream()
                .map((resource -> Pair.of(resource, calcContentHash(resource))))
                .filter(pair -> !documentRepository.existsByFilenameAndContentHash(
                        pair.getFirst().getFilename(), pair.getSecond()
                )
        ).forEach(pair -> {
            long start = System.currentTimeMillis();
            log.info("Start processing document: {}", pair.getFirst().getFilename());
            Resource resource = pair.getFirst();
            String filename = resource.getFilename();
            List<String> lines = new TikaDocumentReader(resource).get().stream()
                    .map(Document::getText)
                    .flatMap(text -> Arrays.stream(text.split("\\r?\\n")))
                    .map(String::trim)
                    .filter(line -> !line.isEmpty())
                    .toList();

            List<Document> gameDocuments = new ArrayList<>();
            for (String line : lines) {
                GameEntryParser.toDocument(line, filename).ifPresentOrElse(
                        gameDocuments::add,
                        () -> log.warn("Skipping line that does not match game entry format: {}", line)
                );
            }

            vectorStore.accept(gameDocuments);

            LoadedDocument document = LoadedDocument.builder()
                    .documentType("txt")
                    .chunkCount(gameDocuments.size())
                    .filename(pair.getFirst().getFilename())
                    .contentHash(pair.getSecond())
                    .build();

            documentRepository.save(document);
            log.info("Finished processing document in {}ms", System.currentTimeMillis() - start);
        });
    }

    @SneakyThrows
    private String calcContentHash(Resource resource) {
        return DigestUtils.md5DigestAsHex(resource.getInputStream());
    }

    @Override
    public void run(String... args) {
        loadDocument();
    }
}
