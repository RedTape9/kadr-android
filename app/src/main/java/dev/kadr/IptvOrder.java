package dev.kadr;

/** How films and series are sorted. Names are stored. */
enum IptvOrder {
    PROVIDER("e.sort"),
    NEWEST("e.added DESC, e.sort"),
    RATING("CAST(replace(e.rating, ',', '.') AS REAL) DESC, e.sort"),
    YEAR("e.year DESC, e.sort"),
    NAME("e.search");

    final String sql;

    IptvOrder(String sql) {
        this.sql = sql;
    }

    static String name(android.content.Context context, IptvOrder order) {
        return context.getString(
                switch (order) {
                    case PROVIDER -> R.string.film_order_provider;
                    case NEWEST -> R.string.film_order_newest;
                    case RATING -> R.string.film_order_rating;
                    case YEAR -> R.string.film_order_year;
                    case NAME -> R.string.film_order_name;
                });
    }
}
