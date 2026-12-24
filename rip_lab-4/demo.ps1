$ErrorActionPreference = "Stop"
$api = "http://localhost:8080/api"
function Invoke-GroceryPost($path, $payload) {
    Invoke-RestMethod -Method Post -Uri "$api/$path" -ContentType 'application/json' -Body ($payload | ConvertTo-Json)
}
function Wait-WarehouseAction($orderId, $action) {
    for ($i = 0; $i -lt 60; $i++) {
        $history = Invoke-RestMethod "$api/warehouse/orders/$orderId/events"
        if ($history -and $history[-1].action -eq $action) {
            $history | Format-Table
            return
        }
        Start-Sleep -Milliseconds 500
    }
    throw "Warehouse action $action did not arrive in 30 seconds"
}
$product = Invoke-GroceryPost 'products' @{name="Apples-$(Get-Random)";category='Fruit';unit='kg';price=150}
Invoke-GroceryPost "products/$($product.id)/inventory/add" @{warehouse='Central';quantity=20} | Out-Null
$cart = Invoke-GroceryPost 'carts' @{customerId=101}
Invoke-GroceryPost "carts/$($cart.id)/items" @{productId=$product.id;quantity=3} | Out-Null
$order = Invoke-RestMethod -Method Post "$api/carts/$($cart.id)/checkout"
$order | Format-List
Wait-WarehouseAction $order.id PICK
Read-Host "Order $($order.id). Press Enter to cancel"
Invoke-RestMethod -Method Patch "$api/orders/$($order.id)/cancel" | Format-List
Wait-WarehouseAction $order.id CANCEL
Invoke-RestMethod "$api/products/$($product.id)/inventory" | Format-Table
