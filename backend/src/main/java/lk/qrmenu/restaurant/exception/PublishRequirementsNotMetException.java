package lk.qrmenu.restaurant.exception;

import lk.qrmenu.shared.exception.AppException;
import org.springframework.http.HttpStatus;

import java.util.List;

/** RE-10 AC4: {@code POST /publish} refused because of unmet requirements → 422 with list. */
public class PublishRequirementsNotMetException extends AppException {
    public static final String CODE = "PUBLISH_REQUIREMENTS_NOT_MET";

    private final List<String> missing;

    public PublishRequirementsNotMetException(List<String> missing) {
        super(CODE, HttpStatus.UNPROCESSABLE_ENTITY, "Publish requirements not met");
        this.missing = List.copyOf(missing);
    }

    public List<String> getMissing() { return missing; }
}
