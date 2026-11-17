package lab.twitter.message;

import com.fasterxml.jackson.annotation.JsonInclude;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

import java.time.OffsetDateTime;
import java.util.List;

final class MessageApi {
    private MessageApi() {}

    record Write(@NotBlank @Size(max = 5000) String text) {}

    record Author(long id, String firstname, String lastname) {}

    record Entry(long id, long authorId, String text, OffsetDateTime createdAt, OffsetDateTime updatedAt,
                 @JsonInclude(JsonInclude.Include.NON_NULL) Author author) {}

    record Page(List<Entry> items, Long next, int limit) {}
}
