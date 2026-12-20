package pro.slide

import android.content.Context
import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext

internal fun planSelection(options:List<Pair<String,String>>,saved:String?):String {
    if(saved!=null)return options.firstOrNull{it.first==saved}?.first.orEmpty()
    val light=Regex("(^|[^a-z0-9])(mini|nano)([^a-z0-9]|$)")
    return options.firstOrNull{(id,label)->
        val name=(id+" "+label).lowercase()
        "astra" !in name && "أسترا" !in name && "استرا" !in name && light.containsMatchIn(name)
    }?.first.orEmpty()
}

private fun Context.planChoices()=getSharedPreferences("plan_model_choice",Context.MODE_PRIVATE)
internal fun Context.preferredPlanModel(account:String,options:List<Pair<String,String>>)=
    planSelection(options,planChoices().getString(account,null))

@Composable internal fun PlanPicker(account:String,options:List<Pair<String,String>>,model:String,select:(String)->Unit){
    val c=LocalContext.current
    var expanded by remember(account,options){mutableStateOf(false)}
    val current=options.firstOrNull{it.first==model}
    val saved=c.planChoices().getString(account,null)
    Column{
        Text(t("ChatGPT model","نموذج ChatGPT"),style=MaterialTheme.typography.labelLarge)
        Box{
            OutlinedButton({expanded=true},Modifier.fillMaxWidth()){
                Text((current?.second?:t("Choose a model","اختر النموذج"))+"  ▾")
            }
            DropdownMenu(expanded=expanded,onDismissRequest={expanded=false}){
                options.distinctBy{it.first}.forEach{(id,label)->
                    DropdownMenuItem(text={
                        Column{
                            Text((if(id==model)"✓ " else "")+label)
                            if(id!=label)Text(id,style=MaterialTheme.typography.bodySmall)
                        }
                    },onClick={
                        c.planChoices().edit().putString(account,id).apply()
                        select(id)
                        expanded=false
                    })
                }
            }
        }
        if(current==null && saved!=null)
            Text(t("Saved model unavailable. Choose another.","النموذج المحفوظ غير متاح. اختر نموذجاً آخر."))
        else if(current!=null && saved==null)
            Text(t("Suggested · tap to save your choice","اقتراح أولي · اختر من القائمة لحفظ تفضيلك"),style=MaterialTheme.typography.bodySmall)
        else if(current!=null && current.first!=current.second)
            Text(current.first,style=MaterialTheme.typography.bodySmall)
    }
}
