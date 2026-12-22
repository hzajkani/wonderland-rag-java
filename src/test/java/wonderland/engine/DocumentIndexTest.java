package wonderland.engine;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.api.io.TempDir;
import org.springframework.ai.document.Document;
import org.springframework.ai.vectorstore.SearchRequest;
import org.springframework.ai.vectorstore.VectorStore;
import org.springframework.boot.test.system.CapturedOutput;
import org.springframework.boot.test.system.OutputCaptureExtension;

import wonderland.FakeEmbeddingModel;
import wonderland.TestSettings;

class DocumentIndexTest {

    @TempDir
    Path folder;

    FakeEmbeddingModel embeddingModel = new FakeEmbeddingModel();
    DocumentIndex documentIndex;

    @BeforeEach
    void createDocuments() throws IOException {
        Files.createDirectories(folder.resolve("data"));
        documentIndex = new DocumentIndex(TestSettings.product(folder, 2000, false));
    }

    private VectorStore load(int chunkSize) {
        return documentIndex.load(embeddingModel, folder.resolve("vector_store"), chunkSize, 10);
    }

    private static List<Document> allChunks(VectorStore store) {
        return store.similaritySearch(SearchRequest.builder().query("the").topK(1000).build());
    }

    @Test
    void everyChunkEndsWithASentenceAlthoughTheLinesAreHardWrapped() throws IOException {
        Files.writeString(folder.resolve("data/story.txt"),
                "The Rabbit looked at its watch and\nhurried on down the long hall. ".repeat(80));

        List<Document> chunks = allChunks(load(120));

        assertThat(chunks).hasSizeGreaterThan(5).allSatisfy(chunk -> assertThat(chunk.getText()).endsWith("."));
    }

    @Test
    void aLongBookIsReadToTheEnd() throws IOException {
        Files.writeString(folder.resolve("data/book.txt"), "A sentence of the book. ".repeat(6000) + "The end.");

        assertThat(allChunks(load(300))).anySatisfy(chunk -> assertThat(chunk.getText()).endsWith("The end."));
    }

    @Test
    void theSecondStartReadsTheIndexFromDisk() throws IOException {
        Files.writeString(folder.resolve("data/story.txt"), "The Caterpillar sat on a mushroom. ".repeat(60));
        int chunks = allChunks(load(60)).size();
        int embedded = embeddingModel.embeddedDocuments;

        assertThat(allChunks(load(60))).hasSize(chunks);
        assertThat(embeddingModel.embeddedDocuments).isEqualTo(embedded);

        load(120);    // another chunk size is another index
        assertThat(embeddingModel.embeddedDocuments).isGreaterThan(embedded);
    }

    @Test
    void readsOtherFormatsAndSkipsHiddenFilesAndFolders() throws IOException {
        Files.createDirectories(folder.resolve("data/subfolder"));
        Files.writeString(folder.resolve("data/page.html"), "<html><body><p>The Hatter drinks tea.</p></body></html>");
        Files.writeString(folder.resolve("data/.DS_Store"), "not a document");

        assertThat(allChunks(load(60))).singleElement()
                .satisfies(chunk -> assertThat(chunk.getText()).isEqualTo("The Hatter drinks tea."));
    }

    @Test
    @ExtendWith(OutputCaptureExtension.class)
    void aFileWithoutTextIsReportedAndLeftOut(CapturedOutput output) throws IOException {
        Files.writeString(folder.resolve("data/story.txt"), "The Hatter drinks tea.");
        Files.writeString(folder.resolve("data/scan.txt"), " \n\n ");

        assertThat(allChunks(load(60))).hasSize(1);
        assertThat(output).contains("No text found in scan.txt").doesNotContain("No text found in story.txt");
    }

    @Test
    void anEmptyFolderIsAnError() {
        assertThatThrownBy(() -> load(60)).hasMessageStartingWith("No documents found in");
    }
}
