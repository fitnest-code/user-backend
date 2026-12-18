package az.fitnest.user.dto.response.admin;

import com.fasterxml.jackson.annotation.JsonInclude;
import io.swagger.v3.oas.annotations.media.Schema;

/** One row of the admin customers table: only what the table shows. Empty values are left out. */
@JsonInclude(JsonInclude.Include.NON_NULL)
@Schema(description = "Admin panel customers table row")
public record AdminCustomerRow(
        @Schema(example = "123") Long id,
        @Schema(example = "Kamal Əliyev") String fullName,
        @Schema(example = "+994501234567") String phoneNumber,
        @Schema(example = "kamal@fitnest.az") String email,
        @Schema(description = "Account status from identity", example = "ACTIVE") String userStatus,
        @Schema(description = "ACTIVE, FROZEN or FINISHED; absent when the customer never subscribed", example = "ACTIVE") String subscriptionStatus,
        @Schema(description = "Plan of the current subscription, else of the last ended one", example = "2") Long packageId,
        @Schema(example = "Silver") String packageName,
        @Schema(description = "Paid months of that subscription, gift months excluded", example = "3") Integer durationMonths
) {}
