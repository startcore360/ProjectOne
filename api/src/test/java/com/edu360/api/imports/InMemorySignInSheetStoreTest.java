package com.edu360.api.imports;
import static org.assertj.core.api.Assertions.assertThat;import java.time.Instant;import java.util.UUID;import org.junit.jupiter.api.Test;
class InMemorySignInSheetStoreTest {
 @Test void consumesOnceAndExpires(){InMemorySignInSheetStore store=new InMemorySignInSheetStore();var key=new InMemorySignInSheetStore.Key(UUID.randomUUID(),UUID.randomUUID(),UUID.randomUUID());byte[] pdf="%PDF-secret".getBytes(java.nio.charset.StandardCharsets.UTF_8);store.put(key,pdf,Instant.now().plusSeconds(60));assertThat(store.consume(key,Instant.now()).orElseThrow()).containsExactly(pdf);assertThat(store.consume(key,Instant.now())).isEmpty();store.put(key,pdf,Instant.now().minusSeconds(1));assertThat(store.consume(key,Instant.now())).isEmpty();store.shutdown();}
}
