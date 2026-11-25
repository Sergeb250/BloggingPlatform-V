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

    var data = {"OkPercent": 100.0, "KoPercent": 0.0};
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
    createTable($("#apdexTable"), {"supportsControllersDiscrimination": true, "overall": {"data": [0.9992829376910594, 500, 1500, "Total"], "isController": false}, "titles": ["Apdex", "T (Toleration threshold)", "F (Frustration threshold)", "Label"], "items": [{"data": [1.0, 500, 1500, "08 Comments page 0"], "isController": false}, {"data": [1.0, 500, 1500, "06 Summaries"], "isController": false}, {"data": [1.0, 500, 1500, "01 Post list"], "isController": false}, {"data": [0.9928562476500815, 500, 1500, "04 Popular"], "isController": false}, {"data": [1.0, 500, 1500, "05 Top-rated"], "isController": false}, {"data": [1.0, 500, 1500, "09 Comments page 50"], "isController": false}, {"data": [1.0, 500, 1500, "00 Login"], "isController": false}, {"data": [1.0, 500, 1500, "10 Stats"], "isController": false}, {"data": [1.0, 500, 1500, "03 One post"], "isController": false}, {"data": [1.0, 500, 1500, "02 Feed"], "isController": false}, {"data": [1.0, 500, 1500, "07 Search"], "isController": false}]}, function(index, item){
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
    createTable($("#statisticsTable"), {"supportsControllersDiscrimination": true, "overall": {"data": ["Total", 79491, 0, 0.0, 4.11152205910102, 0, 1314, 1.0, 4.0, 5.0, 8.0, 266.4175352749941, 1204.3577919194288, 52.913401093859974], "isController": false}, "titles": ["Label", "#Samples", "FAIL", "Error %", "Average", "Min", "Max", "Median", "90th pct", "95th pct", "99th pct", "Transactions/s", "Received", "Sent"], "items": [{"data": ["08 Comments page 0", 7775, 0, 0.0, 1.219035369774918, 0, 121, 1.0, 2.0, 2.0, 3.0, 27.268263599060077, 96.12824290126434, 4.873136951785151], "isController": false}, {"data": ["06 Summaries", 7858, 0, 0.0, 1.2457368287095936, 0, 161, 1.0, 2.0, 2.0, 3.0, 27.28908089486515, 80.79834298077992, 4.743609764927731], "isController": false}, {"data": ["01 Post list", 8134, 0, 0.0, 2.3796410130317156, 1, 177, 2.0, 3.0, 4.0, 6.0, 27.423400582587117, 323.15933667079105, 4.499151658080699], "isController": false}, {"data": ["04 Popular", 7979, 0, 0.0, 16.92129339516224, 0, 1314, 1.0, 2.0, 2.0, 755.7999999999993, 27.316829344279693, 51.829741335962076, 4.695080043548073], "isController": false}, {"data": ["05 Top-rated", 7914, 0, 0.0, 2.673110942633303, 0, 444, 1.0, 2.0, 2.0, 4.0, 27.31489790565074, 43.61009902578072, 5.068193947337539], "isController": false}, {"data": ["09 Comments page 50", 7726, 0, 0.0, 1.233367848822167, 0, 179, 1.0, 2.0, 2.0, 3.0, 27.243171576267482, 98.08842937108155, 4.895257392610563], "isController": false}, {"data": ["00 Login", 500, 0, 0.0, 75.83199999999995, 63, 162, 74.5, 85.0, 88.0, 115.0, 4.162816061809493, 3.859751669809593, 1.0642174218015001], "isController": false}, {"data": ["10 Stats", 7680, 0, 0.0, 2.7117187500000006, 0, 255, 1.0, 2.0, 2.0, 15.0, 27.195563723667576, 18.24253911907443, 11.810849437542272], "isController": false}, {"data": ["03 One post", 8030, 0, 0.0, 0.9641344956413443, 0, 123, 1.0, 1.0, 2.0, 2.0, 27.329564598854404, 29.995539243068055, 4.243555440642432], "isController": false}, {"data": ["02 Feed", 8086, 0, 0.0, 5.562206282463535, 3, 200, 5.0, 7.0, 8.0, 12.0, 27.36740212752275, 321.21656258144054, 4.436512454266383], "isController": false}, {"data": ["07 Search", 7809, 0, 0.0, 1.414649763093867, 0, 158, 1.0, 2.0, 2.0, 3.0, 27.25854251096939, 167.1684350118159, 5.057737379965024], "isController": false}]}, function(index, item){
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
    createTable($("#errorsTable"), {"supportsControllersDiscrimination": false, "titles": ["Type of error", "Number of errors", "% in errors", "% in all samples"], "items": []}, function(index, item){
        switch(index){
            case 2:
            case 3:
                item = item.toFixed(2) + '%';
                break;
        }
        return item;
    }, [[1, 1]]);

        // Create top5 errors by sampler
    createTable($("#top5ErrorsBySamplerTable"), {"supportsControllersDiscrimination": false, "overall": {"data": ["Total", 79491, 0, "", "", "", "", "", "", "", "", "", ""], "isController": false}, "titles": ["Sample", "#Samples", "#Errors", "Error", "#Errors", "Error", "#Errors", "Error", "#Errors", "Error", "#Errors", "Error", "#Errors"], "items": [{"data": [], "isController": false}, {"data": [], "isController": false}, {"data": [], "isController": false}, {"data": [], "isController": false}, {"data": [], "isController": false}, {"data": [], "isController": false}, {"data": [], "isController": false}, {"data": [], "isController": false}, {"data": [], "isController": false}, {"data": [], "isController": false}, {"data": [], "isController": false}]}, function(index, item){
        return item;
    }, [[0, 0]], 0);

});
