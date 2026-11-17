package lab.twitter.message;

import java.time.OffsetDateTime;

record Message(long id, long authorId, String text, OffsetDateTime createdAt, OffsetDateTime updatedAt) {
    MessageApi.Entry toEntry(MessageApi.Author author) {
        return new MessageApi.Entry(id, authorId, text, createdAt, updatedAt, author);
    }
}
