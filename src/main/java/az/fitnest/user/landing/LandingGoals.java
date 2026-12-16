package az.fitnest.user.landing;

import java.util.List;

public record LandingGoals(List<Goal> items) {

    public record Goal(String code, String title, String subtitle, String imageUrl) {
    }
}
