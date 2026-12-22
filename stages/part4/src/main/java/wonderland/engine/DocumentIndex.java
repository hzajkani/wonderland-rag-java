package wonderland.engine;

import java.io.File;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Map;
import java.util.stream.Stream;

import org.apache.tika.Tika;
import org.apache.tika.exception.TikaException;
import org.springframework.ai.document.Document;
import org.springframework.ai.embedding.EmbeddingModel;
import org.springframework.ai.reader.ExtractedTextFormatter;
import org.springframework.ai.transformer.splitter.TokenTextSplitter;
import org.springframework.ai.vectorstore.SimpleVectorStore;
import org.springframework.ai.vectorstore.VectorStore;
import org.springframework.stereotype.Component;

import wonderland.config.WonderlandProperties;

/** The indexing pipeline: turns the files in data/ into a searchable vector store. */
@Component
public class DocumentIndex {

    private final WonderlandProperties settings;

    public DocumentIndex(WonderlandProperties settings) {
        this.settings = settings;
    }

    /** Loads the index from the folder, or builds and saves it if it is not there yet. */
    public VectorStore load(EmbeddingModel embeddingModel, Path folder, int chunkSize, int chunkOverlap) {
        SimpleVectorStore vectorStore = SimpleVectorStore.builder(embeddingModel).build();
        File file = folder.resolve(fileName(chunkSize, chunkOverlap)).toFile();

        if (file.exists()) {
            IO.println("Loading existing vector store from disk...");
            vectorStore.load(file);
            return vectorStore;
        }

        IO.println("Creating new vector store from all files in '" + settings.dataPath() + "'...");
        List<Document> documents = readDocuments(settings.dataPath());                 // 1. Load
        List<Document> chunks = splitter(chunkSize, chunkOverlap).split(documents);    // 2. Chunk
        vectorStore.add(chunks);                                                       // 3. Embed
        folder.toFile().mkdirs();
        vectorStore.save(file);                                                        // 4. Store
        IO.println("Vector store created and saved: " + chunks.size() + " chunks.");
        return vectorStore;
    }

    /** Everything that shapes the chunks is part of the name, so another size gets another file. */
    private String fileName(int chunkSize, int chunkOverlap) {
        String model = settings.embeddingModel().replace("/", "_");
        return "%s_chunk_%d_overlap_%d.json".formatted(model, chunkSize, chunkOverlap);
    }

    /** Tika recognises the format by itself: text, PDF, Word, HTML and many more. */
    private static List<Document> readDocuments(Path folder) {
        Tika tika = new Tika();         // takes seconds to build, so all files share one
        tika.setMaxStringLength(-1);    // the default stops after 100,000 characters

        try (Stream<Path> files = Files.list(folder)) {
            List<Document> documents = files
                    .filter(Files::isRegularFile)
                    .filter(file -> !file.getFileName().toString().startsWith("."))    // .DS_Store and friends
                    .sorted()
                    .map(file -> read(tika, file))
                    .filter(DocumentIndex::hasText)
                    .toList();
            if (documents.isEmpty()) {
                throw new IllegalStateException("No documents found in " + folder.toAbsolutePath());
            }
            return documents;
        } catch (IOException e) {
            throw new UncheckedIOException("Cannot read the folder " + folder.toAbsolutePath(), e);
        }
    }

    private static Document read(Tika tika, Path file) {
        try {
            String text = ExtractedTextFormatter.defaults().format(tika.parseToString(file));
            return new Document(text, Map.of("source", file.getFileName().toString()));
        } catch (IOException | TikaException e) {
            throw new IllegalStateException("Cannot read " + file, e);
        }
    }

    /** A scanned PDF contains only pictures. Without this message it would be missing in silence. */
    private static boolean hasText(Document document) {
        if (document.getText().isBlank()) {
            IO.println("No text found in " + document.getMetadata().get("source") + ", so it is left out.");
            return false;
        }
        return true;
    }

    private static TokenTextSplitter splitter(int chunkSize, int chunkOverlap) {
        return TokenTextSplitter.builder()
                .withChunkSize(chunkSize)
                .withChunkOverlap(chunkOverlap)
                .withPunctuationMarks(List.of('.', '?', '!'))    // the default also cuts at line breaks
                .build();
    }
}
