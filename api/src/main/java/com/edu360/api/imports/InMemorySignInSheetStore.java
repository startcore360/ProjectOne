package com.edu360.api.imports;
import java.security.GeneralSecurityException;import java.security.SecureRandom;import java.time.Duration;import java.time.Instant;import java.util.Arrays;import java.util.Optional;
import java.util.concurrent.ConcurrentHashMap;import java.util.concurrent.ConcurrentMap;import java.util.concurrent.Executors;import java.util.concurrent.ScheduledExecutorService;import java.util.concurrent.TimeUnit;
import javax.crypto.Cipher;import javax.crypto.KeyGenerator;import javax.crypto.SecretKey;import javax.crypto.spec.GCMParameterSpec;import jakarta.annotation.PreDestroy;import org.springframework.stereotype.Component;
/** Encrypted process-local cache. Multi-node deployments require sticky routing for the ten-minute window. */
@Component
public class InMemorySignInSheetStore {
 private static final int NONCE_BYTES=12,TAG_BITS=128;
 public record Key(java.util.UUID tenantId,java.util.UUID importJobId,java.util.UUID requestingUserId){}
 private record Value(byte[] nonce,byte[] ciphertext,Instant expiresAt){}
 private final ConcurrentMap<Key,Value> values=new ConcurrentHashMap<>();private final SecretKey encryptionKey;
 private final ScheduledExecutorService expiry=Executors.newSingleThreadScheduledExecutor(r->{Thread t=new Thread(r,"edu360-sign-in-sheet-expiry");t.setDaemon(true);return t;});
 public InMemorySignInSheetStore(){try{KeyGenerator g=KeyGenerator.getInstance("AES");g.init(256);encryptionKey=g.generateKey();}catch(GeneralSecurityException ex){throw new IllegalStateException("In-memory sign-in sheet encryption is unavailable.",ex);}}
 public void put(Key key,byte[] pdf,Instant expiresAt){byte[] nonce=new byte[NONCE_BYTES];new SecureRandom().nextBytes(nonce);Value value=new Value(nonce,crypt(Cipher.ENCRYPT_MODE,pdf,nonce),expiresAt);values.put(key,value);long delay=Math.max(0,Duration.between(Instant.now(),expiresAt).toMillis());expiry.schedule(()->values.remove(key,value),delay,TimeUnit.MILLISECONDS);}
 public Optional<byte[]> consume(Key key,Instant now){Value value=values.remove(key);if(value==null||!value.expiresAt().isAfter(now))return Optional.empty();return Optional.of(crypt(Cipher.DECRYPT_MODE,value.ciphertext(),value.nonce()));}
 @PreDestroy public void shutdown(){expiry.shutdownNow();values.clear();}
 private byte[] crypt(int mode,byte[] data,byte[] nonce){try{Cipher c=Cipher.getInstance("AES/GCM/NoPadding");c.init(mode,encryptionKey,new GCMParameterSpec(TAG_BITS,nonce));return c.doFinal(Arrays.copyOf(data,data.length));}catch(GeneralSecurityException ex){throw new IllegalStateException("Sign-in sheet is no longer available.",ex);}}
}
