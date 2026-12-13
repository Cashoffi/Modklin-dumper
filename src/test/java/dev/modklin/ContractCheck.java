package dev.modklin;

import java.util.List;

public final class ContractCheck implements Source {
    private static Variant item(String id) {
        return new Variant(id, 1, null, null, null);
    }

    private static Slot slot(String tag, Variant... variants) {
        return Slot.create(0, 0, 18, 18, "input", List.of(variants), tag, variants[0].count(), 1);
    }

    public static void main(String[] args) {
        var a = item("test:a");
        var b = item("test:b");
        var group = slot("#test:both", a, b);
        var fluid = new Variant("test:water", 250, null, null, "fluid");
        var gas = new Variant("test:gas", 50, null, null, "test.Gas");
        assert group.kind().equals("item_tag") && group.entries().equals(List.of("#test:both"));
        assert slot(null, a).kind().equals("item");
        assert slot(null, fluid).kind().equals("fluid") && slot(null, fluid).count() == 250;
        assert slot("#test:liquid", fluid).kind().equals("fluid_tag");
        assert slot(null, gas).kind().equals("other") && slot(null, gas).raw_type().equals("test.Gas");
        assert slot(null, a, fluid).kind().equals("other");
        int[] assignment = new int[2];
        var inputs = List.of(group, slot(null, a));
        assert RecipeIndex.assignAll(inputs, List.of(List.of(a), List.of(b)), assignment);
        assert assignment[0] == 1 && assignment[1] == 0;
        assert !RecipeIndex.assignAll(inputs, List.of(List.of(b), List.of(b)), assignment);
        assert RecipeIndex.isTable("emi:fuel") && !RecipeIndex.isTable("test:fuel");
    }
}
