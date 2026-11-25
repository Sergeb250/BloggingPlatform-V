/*
   Licensed to the Apache Software Foundation (ASF) under one or more
   contributor license agreements.  See the NOTICE file distributed with
   this work for additional information regarding copyright ownership.
   The ASF licenses this file to You under the Apache License, Version 2.0
   (the "License"); you may not use this file except in compliance with
   the License.  You may obtain a copy of the License at

       http://www.apache.org/licenses/LICENSE-2.0

   Unless required by applicable law or agreed to in writing, software
   distributed under the License is distributed on an "AS IS" BASIS,
   WITHOUT WARRANTIES OR CONDITIONS OF ANY KIND, either express or implied.
   See the License for the specific language governing permissions and
   limitations under the License.
*/
var showControllersOnly = false;
var seriesFilter = "";
var filtersOnlySampleSeries = true;

/*
 * Add header in statistics table to group metrics by category
 * format
 *
 */
function summaryTableHeader(header) {
    var newRow = header.insertRow(-1);
    newRow.className = "tablesorter-no-sort";
    var cell = document.createElement('th');
    cell.setAttribute("data-sorter", false);
    cell.colSpan = 1;
    cell.innerHTML = "Requests";
    newRow.appendChild(cell);

    cell = document.createElement('th');
    cell.setAttribute("data-sorter", false);
    cell.colSpan = 3;
    cell.innerHTML = "Executions";
    newRow.appendChild(cell);

    cell = document.createElement('th');
    cell.setAttribute("data-sorter", false);
    cell.colSpan = 7;
    cell.innerHTML = "Response Times (ms)";
    newRow.appendChild(cell);

    cell = document.createElement('th');
    cell.setAttribute("data-sorter", false);
    cell.colSpan = 1;
    cell.innerHTML = "Throughput";
    newRow.appendChild(cell);

    cell = document.createElement('th');
    cell.setAttribute("data-sorter", false);
    cell.colSpan = 2;
    cell.innerHTML = "Network (KB/sec)";
    newRow.appendChild(cell);
}

/*
 * Populates the table identified by id parameter with the specified data and
 * format
 *
 */
function createTable(table, info, formatter, defaultSorts, seriesIndex, headerCreator) {
    var tableRef = table[0];

    // Create header and populate it with data.titles array
    var header = tableRef.createTHead();

    // Call callback is available
    if(headerCreator) {
        headerCreator(header);
    }

    var newRow = header.insertRow(-1);
    for (var index = 0; index < info.titles.length; index++) {
        var cell = document.createElement('th');
        cell.innerHTML = info.titles[index];
        newRow.appendChild(cell);
    }

    var tBody;

    // Create overall body if defined
    if(info.overall){
        tBody = document.createElement('tbody');
        tBody.className = "tablesorter-no-sort";
        tableRef.appendChild(tBody);
        var newRow = tBody.insertRow(-1);
        var data = info.overall.data;
        for(var index=0;index < data.length; index++){
            var cell = newRow.insertCell(-1);
            cell.innerHTML = formatter ? formatter(index, data[index]): data[index];
        }
    }

    // Create regular body
    tBody = document.createElement('tbody');
    tableRef.appendChild(tBody);

    var regexp;
    if(seriesFilter) {
        regexp = new RegExp(seriesFilter, 'i');
    }
    // Populate body with data.items array
    for(var index=0; index < info.items.length; index++){
        var item = info.items[index];
        if((!regexp || filtersOnlySampleSeries && !info.supportsControllersDiscrimination || regexp.test(item.data[seriesIndex]))
                &&
                (!showControllersOnly || !info.supportsControllersDiscrimination || item.isController)){
            if(item.data.length > 0) {
                var newRow = tBody.insertRow(-1);
                for(var col=0; col < item.data.length; col++){
                    var cell = newRow.insertCell(-1);
                    cell.innerHTML = formatter ? formatter(col, item.data[col]) : item.data[col];
                }
            }
        }
    }

    // Add support of columns sort
    table.tablesorter({sortList : defaultSorts});
}

$(document).ready(function() {

    // Customize table sorter default options
    $.extend( $.tablesorter.defaults, {
        theme: 'blue',
        cssInfoBlock: "tablesorter-no-sort",
        widthFixed: true,
        widgets: ['zebra']
    });

    var data = {"OkPercent": 95.54167564074952, "KoPercent": 4.458324359250485};
    var dataset = [
        {
            "label" : "FAIL",
            "data" : data.KoPercent,
            "color" : "#FF6347"
        },
        {
            "label" : "PASS",
            "data" : data.OkPercent,
            "color" : "#9ACD32"
        }];
    $.plot($("#flot-requests-summary"), dataset, {
        series : {
            pie : {
                show : true,
                radius : 1,
                label : {
                    show : true,
                    radius : 3 / 4,
                    formatter : function(label, series) {
                        return '<div style="font-size:8pt;text-align:center;padding:2px;color:white;">'
                            + label
                            + '<br/>'
                            + Math.round10(series.percent, -2)
                            + '%</div>';
                    },
                    background : {
                        opacity : 0.5,
                        color : '#000'
                    }
                }
            }
        },
        legend : {
            show : true
        }
    });

    // Creates APDEX table
    createTable($("#apdexTable"), {"supportsControllersDiscrimination": true, "overall": {"data": [0.15162610381219038, 500, 1500, "Total"], "isController": false}, "titles": ["Apdex", "T (Toleration threshold)", "F (Frustration threshold)", "Label"], "items": [{"data": [0.06713554987212277, 500, 1500, "08 Comments page 0"], "isController": false}, {"data": [0.08098159509202454, 500, 1500, "06 Summaries"], "isController": false}, {"data": [0.09680207433016422, 500, 1500, "01 Post list"], "isController": false}, {"data": [0.31599552572706935, 500, 1500, "04 Popular"], "isController": false}, {"data": [0.3263157894736842, 500, 1500, "05 Top-rated"], "isController": false}, {"data": [0.06614785992217899, 500, 1500, "09 Comments page 50"], "isController": false}, {"data": [0.197, 500, 1500, "00 Login"], "isController": false}, {"data": [0.012362637362637362, 500, 1500, "10 Stats"], "isController": false}, {"data": [0.3027950310559006, 500, 1500, "03 One post"], "isController": false}, {"data": [0.107421875, 500, 1500, "02 Feed"], "isController": false}, {"data": [0.06926952141057935, 500, 1500, "07 Search"], "isController": false}]}, function(index, item){
        switch(index){
            case 0:
                item = item.toFixed(3);
                break;
            case 1:
            case 2:
                item = formatDuration(item);
                break;
        }
        return item;
    }, [[0, 0]], 3);

    // Create statistics table
    createTable($("#statisticsTable"), {"supportsControllersDiscrimination": true, "overall": {"data": ["Total", 9286, 414, 4.458324359250485, 11978.849773853095, 0, 30017, 12621.5, 24523.9, 28995.0, 30014.0, 28.620654582664255, 130.53914957015851, 5.328466153209575], "isController": false}, "titles": ["Label", "#Samples", "FAIL", "Error %", "Average", "Min", "Max", "Median", "90th pct", "95th pct", "99th pct", "Transactions/s", "Received", "Sent"], "items": [{"data": ["08 Comments page 0", 782, 29, 3.70843989769821, 14952.18797953964, 4, 30017, 17164.0, 24391.100000000002, 27648.649999999983, 30012.34, 2.579768282705656, 9.017323771847208, 0.4439356837293157], "isController": false}, {"data": ["06 Summaries", 815, 25, 3.067484662576687, 13559.604907975467, 48, 30017, 13725.0, 26885.4, 28749.199999999993, 30011.0, 2.595243857392146, 7.664903590870155, 0.43728814132774585], "isController": false}, {"data": ["01 Post list", 1157, 61, 5.2722558340535866, 13518.54796888506, 50, 30016, 14042.0, 24299.600000000002, 30001.0, 30014.0, 3.5852734197062985, 40.535736748316594, 0.5571970412972678], "isController": false}, {"data": ["04 Popular", 894, 13, 1.45413870246085, 7221.477628635355, 1, 30016, 5733.5, 19464.0, 25346.5, 30006.05, 2.9362209456996187, 5.606110163093279, 0.4973244754050441], "isController": false}, {"data": ["05 Top-rated", 855, 1, 0.11695906432748537, 6357.471345029242, 1, 30007, 5356.0, 15422.6, 19228.399999999983, 24547.999999999996, 2.8339410009943653, 4.528297978123964, 0.5252138921113689], "isController": false}, {"data": ["09 Comments page 50", 771, 79, 10.246433203631646, 15963.133592736709, 9, 30016, 17437.0, 30001.0, 30008.0, 30015.0, 2.522550819092863, 8.854715586280399, 0.40682675539763713], "isController": false}, {"data": ["00 Login", 500, 1, 0.2, 8690.878, 73, 30012, 5921.5, 19265.9, 21283.6, 23423.290000000005, 3.7259767648088946, 3.4680256468295663, 0.9506334859120817], "isController": false}, {"data": ["10 Stats", 728, 113, 15.521978021978022, 19061.800824175807, 634, 30017, 19854.5, 30003.0, 30010.0, 30015.0, 2.360425265628901, 2.327001275051148, 0.8661455428734935], "isController": false}, {"data": ["03 One post", 966, 0, 0.0, 6315.573498964803, 0, 26364, 5357.0, 15259.6, 16367.9, 24719.940000000006, 3.159929735723889, 3.4681460641537702, 0.49065315232431483], "isController": false}, {"data": ["02 Feed", 1024, 83, 8.10546875, 12936.868164062498, 4, 30016, 13138.0, 26358.0, 30007.0, 30014.75, 3.189584014701989, 35.10545153327415, 0.47515121517232783], "isController": false}, {"data": ["07 Search", 794, 9, 1.1335012594458438, 13956.055415617126, 71, 30016, 14700.0, 24092.0, 26683.0, 30008.15, 2.5420771395549124, 15.491445402170049, 0.4663280332038816], "isController": false}]}, function(index, item){
        switch(index){
            // Errors pct
            case 3:
                item = item.toFixed(2) + '%';
                break;
            // Mean
            case 4:
            // Mean
            case 7:
            // Median
            case 8:
            // Percentile 1
            case 9:
            // Percentile 2
            case 10:
            // Percentile 3
            case 11:
            // Throughput
            case 12:
            // Kbytes/s
            case 13:
            // Sent Kbytes/s
                item = item.toFixed(2);
                break;
        }
        return item;
    }, [[0, 0]], 0, summaryTableHeader);

    // Create error table
    createTable($("#errorsTable"), {"supportsControllersDiscrimination": false, "titles": ["Type of error", "Number of errors", "% in errors", "% in all samples"], "items": [{"data": ["401", 1, 0.24154589371980675, 0.010768899418479432], "isController": false}, {"data": ["Non HTTP response code: java.net.SocketTimeoutException/Non HTTP response message: Read timed out", 413, 99.7584541062802, 4.447555459832005], "isController": false}]}, function(index, item){
        switch(index){
            case 2:
            case 3:
                item = item.toFixed(2) + '%';
                break;
        }
        return item;
    }, [[1, 1]]);

        // Create top5 errors by sampler
    createTable($("#top5ErrorsBySamplerTable"), {"supportsControllersDiscrimination": false, "overall": {"data": ["Total", 9286, 414, "Non HTTP response code: java.net.SocketTimeoutException/Non HTTP response message: Read timed out", 413, "401", 1, "", "", "", "", "", ""], "isController": false}, "titles": ["Sample", "#Samples", "#Errors", "Error", "#Errors", "Error", "#Errors", "Error", "#Errors", "Error", "#Errors", "Error", "#Errors"], "items": [{"data": ["08 Comments page 0", 782, 29, "Non HTTP response code: java.net.SocketTimeoutException/Non HTTP response message: Read timed out", 29, "", "", "", "", "", "", "", ""], "isController": false}, {"data": ["06 Summaries", 815, 25, "Non HTTP response code: java.net.SocketTimeoutException/Non HTTP response message: Read timed out", 25, "", "", "", "", "", "", "", ""], "isController": false}, {"data": ["01 Post list", 1157, 61, "Non HTTP response code: java.net.SocketTimeoutException/Non HTTP response message: Read timed out", 61, "", "", "", "", "", "", "", ""], "isController": false}, {"data": ["04 Popular", 894, 13, "Non HTTP response code: java.net.SocketTimeoutException/Non HTTP response message: Read timed out", 13, "", "", "", "", "", "", "", ""], "isController": false}, {"data": ["05 Top-rated", 855, 1, "Non HTTP response code: java.net.SocketTimeoutException/Non HTTP response message: Read timed out", 1, "", "", "", "", "", "", "", ""], "isController": false}, {"data": ["09 Comments page 50", 771, 79, "Non HTTP response code: java.net.SocketTimeoutException/Non HTTP response message: Read timed out", 79, "", "", "", "", "", "", "", ""], "isController": false}, {"data": ["00 Login", 500, 1, "Non HTTP response code: java.net.SocketTimeoutException/Non HTTP response message: Read timed out", 1, "", "", "", "", "", "", "", ""], "isController": false}, {"data": ["10 Stats", 728, 113, "Non HTTP response code: java.net.SocketTimeoutException/Non HTTP response message: Read timed out", 112, "401", 1, "", "", "", "", "", ""], "isController": false}, {"data": [], "isController": false}, {"data": ["02 Feed", 1024, 83, "Non HTTP response code: java.net.SocketTimeoutException/Non HTTP response message: Read timed out", 83, "", "", "", "", "", "", "", ""], "isController": false}, {"data": ["07 Search", 794, 9, "Non HTTP response code: java.net.SocketTimeoutException/Non HTTP response message: Read timed out", 9, "", "", "", "", "", "", "", ""], "isController": false}]}, function(index, item){
        return item;
    }, [[0, 0]], 0);

});
