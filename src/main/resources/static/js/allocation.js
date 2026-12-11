// Splitting a cheque over invoices (received) or bills (issued): "Apply cheque amount" fills the rows oldest first,
// and a live line shows how much of the cheque is applied and how much is left. The server checks the same rules.
$(function () {
    const $table = $('.alloc-table');
    if (!$table.length) return;

    const $cheque = $('#amount');
    const $rows = $table.find('.alloc-amount');
    const $summary = $('#allocSummary');
    const what = $table.data('kind') || 'invoice';
    const money = n => n.toLocaleString('en-IN', {minimumFractionDigits: 2, maximumFractionDigits: 2});
    const num = v => {
        const n = parseFloat(v);
        return isNaN(n) ? 0 : n;
    };
    const cents = n => Math.round(n * 100) / 100;

    function update() {
        const cheque = num($cheque.val());
        const applied = cents($rows.toArray().reduce((s, el) => s + num(el.value), 0));
        let tooMuchOnRow = false;
        $rows.each(function () {
            const over = num(this.value) > num($(this).data('outstanding')) + 0.001;
            $(this).toggleClass('is-invalid', over);
            tooMuchOnRow = tooMuchOnRow || over;
        });
        $('#allocFill').prop('disabled', cheque <= 0);

        let text, cls;
        if (cheque <= 0) {
            text = 'Enter the cheque amount first, then split it over the ' + what + 's below (or leave them blank).';
            cls = 'text-secondary';
        } else if (applied > cheque + 0.001) {
            text = 'Applied Tk ' + money(applied) + ' is more than the cheque amount Tk ' + money(cheque) + '. Reduce it.';
            cls = 'text-danger fw-semibold';
        } else if (tooMuchOnRow) {
            text = 'Apply no more than the outstanding amount of each ' + what + ' (marked in red).';
            cls = 'text-danger fw-semibold';
        } else {
            const left = cents(cheque - applied);
            text = 'Applied Tk ' + money(applied) + ' of the cheque amount Tk ' + money(cheque)
                + (left > 0 ? ' · Tk ' + money(left) + ' not linked to any ' + what : ' · all of it is linked');
            cls = applied > 0 ? 'text-success' : 'text-secondary';
        }
        $summary.attr('class', 'small mt-2 ' + cls).text(text);
    }

    // fills the rows in the order shown (oldest first), each up to its outstanding amount
    $('#allocFill').on('click', function () {
        let left = num($cheque.val());
        $rows.each(function () {
            const take = cents(Math.min(left, num($(this).data('outstanding'))));
            this.value = take > 0 ? take.toFixed(2) : '';
            left = cents(left - Math.max(take, 0));
        });
        update();
    });
    $('#allocClear').on('click', function () {
        $rows.val('');
        update();
    });

    $cheque.on('input change', update);
    $rows.on('input change', update);
    update();
});
