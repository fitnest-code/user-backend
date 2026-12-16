package az.fitnest.user.dto.dashboard;

import java.util.List;

/** One page of a dashboard list; the summary covers every row that matches the filters. */
public record DashboardPage<T, S>(List<T> content, int page, int size, long totalElements, int totalPages, S summary) {

    public static <T, S> DashboardPage<T, S> of(List<T> rows, int page, int size, S summary) {
        int safeSize = Math.min(Math.max(size, 1), 100);
        long from = Math.min((long) Math.max(page, 0) * safeSize, rows.size());
        long to = Math.min(from + safeSize, rows.size());
        return new DashboardPage<>(rows.subList((int) from, (int) to), Math.max(page, 0), safeSize, rows.size(),
                (rows.size() + safeSize - 1) / safeSize, summary);
    }
}
